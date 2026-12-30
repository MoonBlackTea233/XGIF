// ==UserScript==
// @name         XGIF · Hold to save
// @name:zh-CN   XGIF · 长按保存动图
// @namespace    io.github.xgif
// @version      0.1.0
// @description  Hold an animation on X's mobile website, then choose a format to open in XGIF for Android.
// @match        https://x.com/*
// @match        https://www.x.com/*
// @match        https://mobile.x.com/*
// @match        https://twitter.com/*
// @match        https://www.twitter.com/*
// @match        https://mobile.twitter.com/*
// @grant        none
// @noframes
// @run-at       document-start
// ==/UserScript==

(() => {
  'use strict';

  const mediaArea = '[data-testid="videoPlayer"],[data-testid="videoComponent"],[data-testid="tweetPhoto"]';
  const quote = '[data-testid="quoteTweet"],[data-testid="quotedTweet"],[data-testid="card.wrapper"]';
  const formats = ['gif', 'small', 'mp4'];
  const demo = typeof location !== 'undefined' && location.protocol === 'file:' &&
    document.documentElement.hasAttribute('data-xgif-demo');

  function postId(href) {
    try {
      const u = new URL(href, 'https://x.com/');
      if (u.protocol !== 'https:' || u.port || u.username || u.password ||
          !/^(?:(?:mobile|www)\.)?(?:x|twitter)\.com$/.test(u.hostname)) return null;
      const match = /^\/(?:(?:[a-z0-9_]{1,15}|i\/web)\/)?status\/([1-9]\d{0,19})(?:\/(?:photo|video)\/\d+)?\/?$/i.exec(u.pathname);
      return match ? match[1] : null;
    } catch {
      return null;
    }
  }

  function handoff(id, format) {
    if (typeof id !== 'string' || !/^[1-9]\d{0,19}$/.test(id) || !formats.includes(format)) {
      throw new TypeError('Invalid XGIF link');
    }
    return 'xgif://save/' + id + '?format=' + format;
  }

  // Never use the page URL. The feed and a conversation can show many other posts.
  function articleId(article, target, media) {
    if (article.parentElement?.closest('article') || target.closest(quote) || media.closest(quote)) return null;
    const ids = new Set();
    for (const time of article.querySelectorAll('time')) {
      const link = time.closest('a[href]');
      const id = link && article.contains(link) && postId(link.href);
      if (!id || time.closest('article') !== article) return null;
      ids.add(id);
    }
    if (ids.size !== 1) return null;
    const [id] = ids;
    for (const node of [target, media]) {
      const link = node.closest('a[href]');
      if (link && postId(link.href) !== id) return null;
      const card = node.closest('[role="link"]:not(a)');
      if (card && card !== article && article.contains(card)) return null;
    }
    return id;
  }

  function isGifSource(src) {
    return /^https:\/\/(?:pbs\.twimg\.com\/tweet_video_thumb|video\.twimg\.com\/tweet_video)\//i.test(src || '');
  }

  function findMedia(target) {
    if (!target?.closest || target.isConnected === false || target.closest('button,input,[role="slider"]')) return null;
    const article = target.closest('article');
    if (!article) return null;
    const area = target.closest(mediaArea) || target.closest('video,img');
    if (!area || !article.contains(area)) return null;
    const video = area.matches('video') ? area : area.querySelector('video');
    const poster = area.matches('img') ? area : area.querySelector('img[src*="/tweet_video_thumb/"]');
    const media = video || poster || area;
    let known = isGifSource(video?.poster) || isGifSource(video?.currentSrc) || isGifSource(poster?.src);
    if (!known) {
      // Only search for an exact badge within this player, never in the post text.
      const player = target.closest('[data-testid="videoPlayer"]') || area;
      known = !!player.querySelector('[aria-label="GIF" i]') ||
        Array.from(player.querySelectorAll('span,div')).some(n =>
          n.childElementCount === 0 && /^gif$/i.test(n.textContent.trim()));
    }
    if (!known && !video && !area.matches('[data-testid="videoComponent"],[data-testid="videoPlayer"]')) return null;
    const id = articleId(article, target, media);
    return id && { id, known, area };
  }

  function gesture(open, find = findMedia, schedule = setTimeout, clear = clearTimeout) {
    let pending = null;
    let held = null;
    function cancel() {
      if (pending) clear(pending.timer);
      pending = null;
    }
    function down(e) {
      cancel();
      held = null;
      if (!e.isPrimary || e.button !== 0 || (!demo && !['touch', 'pen'].includes(e.pointerType))) return;
      const item = find(e.target);
      if (!item) return;
      const { pointerId, clientX, clientY, target } = e;
      const timer = schedule(() => {
        pending = null;
        // X recycles DOM while scrolling and updating the feed.
        const current = find(target);
        if (current?.id !== item.id || current.area !== item.area) return;
        held = current.area;
        open(current);
      }, 470);
      pending = { pointerId, clientX, clientY, timer, area: item.area };
    }
    function move(e) {
      if (pending && pending.pointerId === e.pointerId &&
          Math.hypot(e.clientX - pending.clientX, e.clientY - pending.clientY) > 10) cancel();
    }
    function end(e) {
      if (pending?.pointerId === e.pointerId) cancel();
    }
    function context(e) {
      if (e.pointerType === 'mouse') return;
      if ((pending?.area || held)?.contains(e.target)) {
        e.preventDefault();
        e.stopImmediatePropagation();
      }
    }
    function click(e) {
      // Discard the synthetic click generated on release. A new tap starts with down().
      if (held && e.detail > 0) {
        e.preventDefault();
        e.stopImmediatePropagation();
        held = null;
      }
    }
    return { down, move, end, cancel, context, click };
  }

  const css = [
    ':host{all:initial;color-scheme:light dark}',
    'dialog{--ink:#161630;--muted:#595971;--paper:#fff;--tint:#f2f1fa;--accent:#5445df;',
    'position:fixed;inset:auto 0 0;margin:0 auto;width:min(100%,440px);max-width:100%;box-sizing:border-box;',
    'max-height:90vh;max-height:90dvh;overflow:auto;overscroll-behavior:contain;padding:12px 18px calc(18px + env(safe-area-inset-bottom));',
    'border:none;border-radius:24px 24px 0 0;box-shadow:0 12px 56px #05052535;background:var(--paper);color:var(--ink);',
    'font:16px/1.5 system-ui,sans-serif;-webkit-tap-highlight-color:transparent}',
    'dialog::backdrop{background:#09091e80}',
    'dialog:before{content:"";display:block;width:38px;height:4px;border-radius:8px;background:var(--muted);opacity:.35;margin:0 auto 16px}',
    'h2{margin:0;display:flex;align-items:center;gap:10px;font-size:21px;font-weight:700}',
    'b{display:inline-flex;align-items:center;gap:4px;letter-spacing:.4px;border-radius:8px;background:#5445df;color:white;padding:5px 8px;font-size:13px}',
    'b:after{content:"✦";color:#dbff76}p{font-size:14px;margin:9px 0 16px;color:var(--muted)}',
    'a,button{display:flex;align-items:center;gap:14px;min-height:54px;border:0;box-sizing:border-box;border-radius:15px;',
    'padding:10px 16px;font:inherit;font-weight:600;text-decoration:none;background:var(--tint);color:var(--ink);margin:7px 0 0;cursor:pointer}',
    'svg{color:var(--accent)}a:first-of-type{background:#5445df;color:white}a:first-of-type svg{color:#dbff76}',
    'a:after{content:"↗";margin-left:auto;opacity:.7}button{width:100%;justify-content:center;background:transparent}',
    'a:active,button:active{opacity:.75}:focus-visible{outline:2px solid var(--accent);outline-offset:2px}',
    '@media(prefers-color-scheme:dark){dialog{--ink:#f8f8ff;--muted:#b7b6cc;--paper:#191925;--tint:#29293b;--accent:#bdb4ff}}'
  ].join('');

  function showSheet({ id, known }) {
    const zh = /^zh/i.test(document.documentElement.lang || navigator.language);
    const host = document.createElement('div');
    const root = host.attachShadow({ mode: 'closed' });
    function add(parent, tag, text) {
      const el = document.createElement(tag);
      if (text) el.textContent = text;
      parent.appendChild(el);
      return el;
    }
    add(root, 'style', css);
    const dialog = add(root, 'dialog');
    dialog.setAttribute('aria-labelledby', 'title');
    dialog.setAttribute('aria-describedby', 'help');
    const title = add(dialog, 'h2');
    title.id = 'title';
    add(title, 'b', 'XGIF');
    title.append(known ? (zh ? '保存动图' : 'Save animation') : (zh ? '检查是否为动图' : 'Check for a GIF'));
    const help = add(dialog, 'p', zh ?
      '选择格式后在 XGIF 中确认。仅支持公开帖子中的 GIF。' :
      'Choose a format, then confirm in XGIF. Only GIFs from public posts are supported.');
    help.id = 'help';
    const labels = zh ? ['保存 GIF', '保存为小体积 GIF', '保存 MP4'] :
      ['Save GIF', 'Save smaller GIF', 'Save MP4'];
    const paths = [
      'M12 3v12m-5-5 5 5 5-5M4 14v4a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-4',
      'M4 4l6 6m-6 0h6V4m10 16-6-6m6 0h-6v6',
      'M6 4v16l14-8Z'
    ];
    formats.forEach((format, i) => {
      const action = add(dialog, 'a');
      action.href = handoff(id, format);
      action.target = '_self';
      action.rel = 'noreferrer';
      const ns = 'http://www.w3.org/2000/svg';
      const icon = document.createElementNS(ns, 'svg');
      const path = document.createElementNS(ns, 'path');
      icon.setAttribute('viewBox', '0 0 24 24');
      icon.setAttribute('width', '22');
      icon.setAttribute('height', '22');
      icon.setAttribute('aria-hidden', 'true');
      path.setAttribute('d', paths[i]);
      path.setAttribute('fill', 'none');
      path.setAttribute('stroke', 'currentColor');
      path.setAttribute('stroke-width', '2');
      path.setAttribute('stroke-linecap', 'round');
      path.setAttribute('stroke-linejoin', 'round');
      icon.appendChild(path);
      action.append(icon, labels[i]);
      action.addEventListener('click', event => {
        if (demo) {
          event.preventDefault();
          dialog.close();
          document.dispatchEvent(new CustomEvent('xgif-preview', { detail: format }));
          return;
        }
        help.textContent = zh ? '若未打开应用，请检查是否已安装 XGIF，并允许浏览器打开外部应用。' :
          'If nothing opens, check that XGIF is installed and your browser allows external apps.';
      });
    });
    const cancel = add(dialog, 'button', zh ? '取消' : 'Cancel');
    cancel.autofocus = true;
    cancel.onclick = () => dialog.close();
    dialog.addEventListener('click', e => {
      e.stopPropagation();
      if (e.target === dialog) {
        const box = dialog.getBoundingClientRect();
        if (e.clientY < box.top || e.clientX < box.left || e.clientX > box.right) dialog.close();
      }
    });
    const leave = () => { if (document.hidden) dialog.close(); };
    dialog.onclose = () => {
      document.removeEventListener('visibilitychange', leave);
      host.remove();
    };
    document.addEventListener('visibilitychange', leave);
    document.body.appendChild(host);
    dialog.showModal();
  }

  if (typeof document === 'undefined') {
    if (typeof module === 'object') module.exports = { gesture, postId, handoff, findMedia, showSheet };
    return;
  }
  if (window.top !== window || !window.HTMLDialogElement?.prototype.showModal) return;
  const hold = gesture(showSheet);
  const passive = { capture: true, passive: true };
  window.addEventListener('pointerdown', hold.down, passive);
  window.addEventListener('pointermove', hold.move, passive);
  window.addEventListener('pointerup', hold.end, passive);
  window.addEventListener('pointercancel', hold.end, passive);
  window.addEventListener('scroll', hold.cancel, passive);
  window.addEventListener('blur', hold.cancel);
  window.addEventListener('pagehide', hold.cancel);
  document.addEventListener('visibilitychange', hold.cancel);
  window.addEventListener('contextmenu', hold.context, true);
  window.addEventListener('click', hold.click, true);
})();
