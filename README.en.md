# XGIF

Save a GIF from a public post in the official X app for Android. Hold the image in a post or in the full-screen viewer, then choose a GIF size or the original MP4. No root required.

**[Download XGIF.apk](https://github.com/MoonBlackTea233/XGIF/releases/download/v0.1.0-alpha.6/XGIF.apk)** · [Release and checksums](https://github.com/MoonBlackTea233/XGIF/releases/tag/v0.1.0-alpha.6) · [简体中文](README.md)

Android 10+ · 0.1.0 Alpha 6 · [MIT](LICENSE)

<img src="docs/viewer-en.png" width="254" alt="XGIF settings rendered in a test environment">

## Get started

1. Open **Hold in X** and tap **Enable in Accessibility**. Review the disclosure and turn on **XGIF · Hold GIFs in X** in Android settings.
2. Return to XGIF, tap **Enable ball and saving**, then **Open X**.
3. Hold a GIF for half a second. In full screen, press inside the four corner marks. If the marks are missing, tap the player once to reveal the controls. Start swipes outside the marks.
4. Choose a format. XGIF uses the X menu to copy the link, **replacing the clipboard contents**. If a post contains several GIFs, choose one.

Tap the floating button to pause or resume, and drag to move it. It appears only in X. The service runs in its own process with no session timeout. Closing the settings screen preserves your choice. When Android reconnects the service, XGIF restores the previous state. Check **Background operation** if a device restricts background activity or auto-start. If Android revokes access, only you can enable it again.

Use **Language** to choose English, 简体中文, 繁體中文, 日本語, 한국어, Español, Русский, Français, العربية or the system default. Compatibility with X menus varies across versions and locales. Sharing a post to XGIF and pasting a link work without Accessibility.

## Privacy and limits

The optional accessibility service can inspect X controls, show an overlay and tap the player or menu actions. It does not capture screenshots or monitor the clipboard in the background. A foreground window checks the copied link after you choose a format. Post IDs are sent to [FxTwitter](https://github.com/FxEmbed/FxEmbed) for lookup. XGIF downloads media from `video.twimg.com`. These services can see network metadata including IP addresses. Local video conversion is offline. No X credentials are required.

Save only content you have permission to use. XGIF supports GIFs attached directly to public posts. GIFs go to `Pictures/XGIF` at up to 640 px / 15 fps or 360 px / 10 fps. MP4s go to `Movies/XGIF`. Input is limited to 32 MiB. GIF encoding accepts up to 30 seconds and produces files up to 48 MiB. If Android frame extraction fails, XGIF tries JCodec and then MediaCodec. You can keep the downloaded MP4 if conversion fails.

## Build

With JDK 17, Android SDK 36 and Build Tools 35.0.0, run `./gradlew :app:assembleLab :app:testLabUnitTest` or use `.\gradlew.bat` on Windows. The output is `app/build/outputs/apk/lab/app-lab.apk`. This prerelease uses the same package and local debug signing key as Lab 5. Your own build uses a different key. Use a dedicated release key for distribution.

The optional `:app:assembleDebug` build omits Accessibility and handles the [mobile browser userscript](web/xgif.user.js). Run `node --test tools/tests/longpress.test.cjs` for gesture tests. Android tests use simulated X controls. Device-specific background behavior and interaction with live X menus still require testing.

Independent project, unaffiliated with X. [MIT](LICENSE) · [JCodec license](app/src/main/assets/JCodec-LICENSE.txt)
