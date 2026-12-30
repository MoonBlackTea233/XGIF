// Run from the repository root with node --test tools/tests/longpress.test.cjs
const test = require('node:test');
const assert = require('node:assert/strict');
const { gesture, postId, handoff, findMedia, showSheet } = require('../../web/xgif.user.js');

test('URL parsing preserves large IDs and excludes lookalike hosts and paths', () => {
  const id = '1987654321098765432';
  for (const path of ['/Alice/status/', '/i/web/status/', 'https://mobile.twitter.com/alice/status/']) {
    assert.equal(postId(path + id + '/video/1?s=20#fragment'), id);
  }
  for (const bad of ['https://x.com.evil.test/u/status/1', 'https://evil@x.com/u/status/1',
    'https://x.com:3333/u/status/1', 'http://x.com/u/status/1', 'https://x.com/u/status/09',
    '/u/status/1abc', '/search?q=/u/status/3', '/u/status/1/extra', '/u/status/123456789012345678901']) {
    assert.equal(postId(bad), null, bad);
  }
  assert.throws(() => handoff(id, 'gif&x=true'));
  assert.throws(() => handoff('1?format=small', 'gif'));
});

// The fixture lists the selectors that each element matches. It makes no requests to X.
function node(parentElement, selectors, attributes = {}) {
  const n = {
    parentElement, selectors, children: [], ...attributes,
    matches(query) { return query.split(',').some(s => this.selectors.includes(s)); },
    closest(q) { return this.matches(q) ? this : this.parentElement?.closest(q) || null; },
    contains(el) { return this === el || this.children.some(c => c.contains(el)); },
    querySelectorAll(q) {
      return this.children.flatMap(c => [...(c.matches(q) ? [c] : []), ...c.querySelectorAll(q)]);
    },
    querySelector(q) { return this.querySelectorAll(q)[0] || null; }
  };
  parentElement?.children.push(n);
  return n;
}

function fixture() {
  const article = node(null, ['article']);
  const link = node(article, ['a[href]'], { href: '/u/status/987' });
  node(link, ['time']);
  const area = node(article, ['[data-testid="videoPlayer"]']);
  const video = node(area, ['video'], { poster: 'https://pbs.twimg.com/tweet_video_thumb/file.jpg' });
  const overlay = node(area, ['div'], { childElementCount: 0, textContent: '' });
  return { article, area, video, overlay, link };
}

test('GIF poster, badge and unclassified video use the timestamp of the containing article', () => {
  const { article, video, overlay, area } = fixture();
  assert.deepEqual(findMedia(overlay), { id: '987', known: true, area });
  video.poster = 'https://pbs.twimg.com/ext_tw_video_thumb/file.jpg';
  node(article, ['span'], { childElementCount: 0, textContent: 'GIF' });
  assert.equal(findMedia(video).known, false, 'a mention elsewhere is not a badge');
  overlay.textContent = ' GIF ';
  assert.equal(findMedia(video).known, true);
  assert.equal(findMedia(node(area, ['button'])), null);
  assert.equal(findMedia(node(article, ['img'], { src: 'https://pbs.twimg.com/media/image.jpg' })), null);
});

test('missing timestamps, quoted content and conflicting post IDs fail closed', () => {
  for (const change of [
    ({ link }) => { link.children = []; },
    ({ area }) => area.selectors.push('[data-testid="quoteTweet"]'),
    ({ area }) => area.selectors.push('[role="link"]:not(a)'),
    ({ area }) => { area.selectors.push('a[href]'); area.href = '/other/status/123'; },
    ({ article }) => node(node(article, ['a[href]'], { href: '/other/status/456' }), ['time']),
    ({ article }) => { article.parentElement = node(null, ['article']); }
  ]) {
    const f = fixture();
    change(f);
    assert.equal(findMedia(f.overlay), null);
  }
});

function press() {
  const f = fixture();
  let tick, opened = 0;
  const controller = gesture(() => opened++, findMedia, (fn, ms) => {
    assert.ok(ms >= 400 && ms <= 550);
    tick = fn;
  }, () => { tick = null; });
  const finger = { isPrimary: true, pointerType: 'touch', button: 0, pointerId: 1,
    clientX: 15, clientY: 20, target: f.overlay };
  controller.down(finger);
  return { ...f, controller, finger, advance() { tick?.(); return opened; } };
}

test('tap, cancellation, drag, multi-touch, stale article and mouse all leave the sheet closed', () => {
  for (const cancel of [
    ({ controller, finger }) => controller.end(finger),
    ({ controller }) => controller.cancel(),
    ({ controller, finger }) => controller.move({ ...finger, clientX: 28 }),
    ({ controller, finger }) => controller.down({ ...finger, isPrimary: false, pointerId: 2 }),
    ({ controller, finger }) => controller.down({ ...finger, pointerType: 'mouse' }),
    ({ link }) => { link.href = '/u/status/123'; },
    ({ overlay }) => { overlay.isConnected = false; }
  ]) {
    const p = press();
    cancel(p);
    assert.equal(p.advance(), 0);
  }
});

test('a stationary hold consumes its context menu and release click, but permits a fresh tap', () => {
  const { controller, finger, advance } = press();
  controller.move({ ...finger, clientX: 18, clientY: 21 });
  let suppressed = 0;
  const e = { ...finger, detail: 1, preventDefault() { suppressed++; }, stopImmediatePropagation() {} };
  controller.context(e);
  assert.equal(advance(), 1);
  controller.end(finger);
  controller.click(e);
  controller.down({ ...finger, target: node(null, ['a']) });
  controller.click(e);
  assert.equal(suppressed, 2);
});

test('the modal exposes three ordinary links in either language and can be dismissed', () => {
  const el = tag => ({
    tag, children: [], append(...items) { this.children.push(...items); },
    appendChild(child) { this.append(child); },
    attachShadow() { return this.shadow = el('shadow'); },
    remove() { this.removed = true; },
    setAttribute() {}, addEventListener() {}, showModal() {}, close() { this.onclose(); }
  });
  try {
    for (const lang of ['zh-CN', 'en']) {
      global.document = { documentElement: { lang }, createElement: el, createElementNS: (_, tag) => el(tag),
        addEventListener() {}, removeEventListener() {}, body: el('body') };
      showSheet({ id: '123', known: false });
      const [host] = document.body.children;
      const modal = host.shadow.children.find(n => n.tag === 'dialog');
      assert.match(modal.children[0].children[1], /检查是否为动图|Check for a GIF/);
      const links = modal.children.filter(n => n.tag === 'a');
      assert.deepEqual(links.map(n => n.href), ['xgif://save/123?format=gif',
        'xgif://save/123?format=small', 'xgif://save/123?format=mp4']);
      modal.children.find(n => n.tag === 'button').onclick();
      assert.equal(host.removed, true);
    }
  } finally {
    delete global.document;
  }
});
