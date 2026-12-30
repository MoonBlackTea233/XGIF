# XGIF

**Hold a GIF in the official X app → choose GIF or Small GIF → wait for “Saved to gallery”.**

**[Download XGIF.apk](https://github.com/MoonBlackTea233/XGIF/releases/download/v0.1.0-alpha.7/XGIF.apk)** · [Release and checksums](https://github.com/MoonBlackTea233/XGIF/releases/tag/v0.1.0-alpha.7) · [简体中文](README.md)

Android 10+ · 0.1.0 Alpha 7 prerelease · No root required · [MIT](LICENSE)

## Save with a long press

1. **Set up once.** In XGIF, open **Hold in X** → **Enable in Accessibility**. Read the disclosure, tap **Open settings** and enable **XGIF · Hold GIFs in X**.
2. **Open X.** Return to XGIF and tap **Enable ball and saving** → **Open X**. Tap the floating button to switch between active (purple) and paused (gray).
3. **Hold the GIF** in a public post for half a second. In full screen, hold inside the four corner marks. If they are missing, tap the player once to reveal the controls.
4. **Choose GIF or Small GIF** in the XGIF menu. Select the animation if prompted. **MP4** saves the original video.
5. **Keep browsing** while XGIF saves in the background. Tap × to cancel. When you see **Saved to gallery**, find the GIF in your gallery or in `Pictures/XGIF`.

<img src="docs/viewer-en.png" width="242" alt="Hold in X settings rendered in a test environment">

Hold the animation itself. The floating button only pauses and resumes detection. Start swipes outside the corner marks in full screen.

Choosing a format **replaces the clipboard contents** with the link from X. XGIF reads the new link in a brief, visible overlay and saves in the background without opening the Paste page. Compatibility varies by phone and X version.

## What if X only copied the link?

If no download starts and you already copied the link, start at step 2 below. If the progress bar appears, wait for the result without pasting again. Manual saving works without Accessibility.

1. **Copy the link in X.** Open the original public post, hold the GIF and tap **Copy GIF link**. If that option is missing, open the post’s share menu and tap **Copy link**.
2. **Switch to XGIF.** Tap the **Paste** tab, then **Paste and choose format**. Keep the link on your clipboard until XGIF reads it.
3. **Pick a format.** Choose **GIF** or **Small GIF**. If the post has several GIFs, select the one you want. The **MP4** option saves a video.
4. **Wait for “Saved to gallery”.** Keep the save window open while XGIF downloads and converts the file. Tap **Open** to view the GIF, or find it in `Pictures/XGIF`.

<p>
  <img src="docs/paste-en.png" width="248" alt="Step 2. Tap Paste and choose format on the Paste tab">
  <img src="docs/format-en.png" width="278" alt="Step 3. Select GIF or Small GIF">
</p>

For a shortcut, tap **Add Quick Settings tile** on the **Paste** tab. Next time, copy the link, pull down Quick Settings and tap **Paste X GIF** to go straight to step 3.

Drag the floating button to reposition it. It appears only in X. The service runs in its own process with no session timeout. Closing the settings screen preserves your choice. When Android reconnects the service, XGIF restores the previous state. Check **Background operation** if a device restricts background activity or auto-start. If Android revokes access, only you can enable it again.

Use **Language** to choose English, 简体中文, 繁體中文, 日本語, 한국어, Español, Русский, Français, العربية or the system default. Compatibility with X menus varies across versions and locales. Sharing a post to XGIF and pasting a link work without Accessibility.

## Privacy and limits

The optional accessibility service can inspect X controls, show an overlay and tap the player or menu actions. It does not capture screenshots or monitor the clipboard in the background. A foreground window checks the copied link after you choose a format. Post IDs are sent to [FxTwitter](https://github.com/FxEmbed/FxEmbed) for lookup. XGIF downloads media from `video.twimg.com`. These services can see network metadata including IP addresses. Local video conversion is offline. No X credentials are required.

Save only content you have permission to use. XGIF supports GIFs attached directly to public posts. GIFs go to `Pictures/XGIF` at up to 640 px / 15 fps or 360 px / 10 fps. MP4s go to `Movies/XGIF`. Input is limited to 32 MiB. GIF encoding accepts up to 30 seconds and produces files up to 48 MiB. If Android frame extraction fails, XGIF tries JCodec and then MediaCodec. You can keep the downloaded MP4 if conversion fails.

## Build

With JDK 17, Android SDK 36 and Build Tools 35.0.0, run `./gradlew :app:assembleLab :app:testLabUnitTest` or use `.\gradlew.bat` on Windows. The output is `app/build/outputs/apk/lab/app-lab.apk`. This prerelease uses the same package and local debug signing key as Alpha 6. Your own build uses a different key. Use a dedicated release key for distribution.

The optional `:app:assembleDebug` build omits Accessibility and handles the [mobile browser userscript](web/xgif.user.js). Run `node --test tools/tests/longpress.test.cjs` for gesture tests. Android tests use simulated X controls. Device-specific background behavior and interaction with live X menus still require testing.

Independent project, unaffiliated with X. [MIT](LICENSE) · [JCodec license](app/src/main/assets/JCodec-LICENSE.txt)
