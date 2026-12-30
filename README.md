# XGIF

在 Android 官方 X 客户端长按公开帖里的 GIF，选择高清 GIF、轻量 GIF 或原始 MP4，保存到相册。支持帖子页和全屏播放，无需 Root。

**[下载 XGIF.apk](https://github.com/MoonBlackTea233/XGIF/releases/download/v0.1.0-alpha.6/XGIF.apk)** · [版本说明与校验值](https://github.com/MoonBlackTea233/XGIF/releases/tag/v0.1.0-alpha.6) · [使用指南](docs/lab.md) · [English](README.en.md)

Android 10 及以上 · 0.1.0 Alpha 6 · [MIT](LICENSE)

<p>
  <img src="docs/viewer-zh.png" width="244" alt="长按直存首页和语言入口">
  <img src="docs/sheet-zh.png" width="286" alt="高清 GIF、轻量 GIF 和原始 MP4 选项">
</p>

## 第一次使用

1. 打开 XGIF，在「长按直存」点「开启直存服务」。阅读权限说明，在系统无障碍设置中启用「XGIF · 画面长按」。
2. 回到 XGIF，点「开启悬浮球和直存」，再点「打开 X」。
3. 在帖子上长按 GIF。全屏时，等四个角标出现，在框内按住画面约半秒。若看不到角标，先轻点播放器唤出控件。
4. 选择格式。XGIF 会通过 X 菜单复制链接，**覆盖剪贴板原有内容**。同一帖子有多个 GIF 时，再选要保存的那一个。

<img src="docs/hold-zh.png" width="392" alt="全屏时在四角标记内按住 GIF">

上图为模拟渲染。**轻点悬浮球只切换暂停和恢复**，紫色代表开启，灰色代表暂停。可拖到屏幕边缘。框内轻点会切换播放控件，滑动请从框外开始。

应用默认跟随系统。在首页点「语言」可选择简体中文、繁體中文、English、日本語、한국어、Español、Русский、Français 或 العربية。X 自己的菜单文字由 X 的语言设置决定。

## 退出后怎样保持可用

直存服务在独立进程中运行，没有计时限制。关闭主界面会保留开关选择。悬浮球只在 X 前台出现。系统重新连接服务时，XGIF 会恢复上次的开启或暂停状态。

- **等待系统重连** 表示系统里仍有授权。若持续未连接，点「后台运行说明」，检查手机的自启动、后台活动和电池限制。
- **等待开启** 时请查看系统无障碍设置。若系统已关闭开关，需手动重新授权。XGIF 无法自行授予权限。
- 若 X 的版本或语言导致菜单无法识别，仍可从 X 分享到 XGIF，或在「粘贴保存」中贴入公开帖子链接。上述方式无需开启无障碍服务。

## 文件和隐私

| 格式 | 画面与帧率 | 保存到 |
| --- | --- | --- |
| 高清 GIF | 长边最多 640 像素，目标 15 帧/秒 | `Pictures/XGIF` |
| 轻量 GIF | 长边最多 360 像素，目标 10 帧/秒 | `Pictures/XGIF` |
| 原始 MP4 | X 提供的动图视频 | `Movies/XGIF` |

输入上限 32 MiB，转 GIF 最长 30 秒，GIF 输出上限 48 MiB。可从「常规保存」选择本地短视频，离线转为 GIF。系统取帧失败后会尝试 JCodec 软件解码和 MediaCodec 顺序解码。转换失败时可选择保留已下载的 MP4。

- 无障碍服务可读取控件和执行轻点。它检查官方 X 的界面，在识别到的画面上显示长按区域和保存选项。不会截屏、录屏或后台监听剪贴板。详见[服务行为与权限](docs/lab.md#隐私和边界)。
- 查询帖子时，XGIF 将帖子编号发给第三方 [FxTwitter](https://github.com/FxEmbed/FxEmbed)，从 `video.twimg.com` 下载媒体。两者可看到 IP 等常规请求信息。直链跳过帖子查询。无需 X 登录凭据，本地视频不上传。
- 仅支持公开原帖直接附带的 GIF。请仅保存有权使用的内容。第三方解析服务、X 的控件和手机后台策略均可能变化。此为测试版，真机兼容性仍待验证。欢迎参考[真机检查表](docs/checks.md)提交反馈。

## 从源码构建

使用 JDK 17、Android SDK Platform 36 和 Build Tools 35.0.0。配置 `ANDROID_HOME` 或本机的 `local.properties`。Windows 下推荐使用纯英文的项目路径。

```sh
./gradlew :app:assembleLab :app:testLabUnitTest
```

Windows 下用 `.\gradlew.bat`。APK 位于 `app/build/outputs/apk/lab/app-lab.apk`。此 Alpha 保留 Lab 5 的包名 `io.github.xgif.lab` 和本地调试签名，便于覆盖安装。自行构建会使用自己的密钥，正式发行前请配置独立发行签名。

还可构建不含无障碍服务的精简包 `./gradlew :app:assembleDebug :app:testDebugUnitTest`，搭配[可选的手机网页脚本](web/README.md)。[ADB 长按事件实验](docs/long-press.md)仅供开发者调试。

额外检查需要 Node.js 20+ 和完整 JDK，在项目根目录执行。

```sh
node --test tools/tests/longpress.test.cjs
javac -encoding UTF-8 -d build/verify app/src/main/java/io/github/xgif/GifEncoder.java tools/tests/GifEncoderTest.java
java -cp build/verify GifEncoderTest
```

应用测试使用 Robolectric 模拟 Android 14。网页测试使用离线页面结构。GIF 编解码测试通过 JDK ImageIO 独立比对帧内容、时长和循环标记。日常测试不请求真实帖子。[GitHub Actions 示例](tools/check.yml.example)列出了 Linux 上的完整构建和测试步骤。

## 贡献

提交兼容性问题时请说明 Android、X 或浏览器版本，以及出错步骤。请勿附带账号凭据、个人链接、调试密钥或无权公开的媒体。

独立项目，与 X 无隶属关系。项目原创代码采用 [MIT 许可证](LICENSE)，Gradle Wrapper 按其自带许可分发。JCodec 使用 [BSD 两条款许可](app/src/main/assets/JCodec-LICENSE.txt)。
