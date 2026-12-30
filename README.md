# XGIF

**在 X 里复制 GIF 链接 → 打开 XGIF 的「粘贴保存」→ 选择 GIF 格式 → 等待「已保存到相册」。**

**[下载 XGIF.apk](https://github.com/MoonBlackTea233/XGIF/releases/download/v0.1.0-alpha.6/XGIF.apk)** · [版本说明与校验值](https://github.com/MoonBlackTea233/XGIF/releases/tag/v0.1.0-alpha.6) · [使用指南](docs/lab.md) · [English](README.en.md)

Android 10 及以上 · 0.1.0 Alpha 6 · 无需 Root · [MIT](LICENSE)

## 怎样把 GIF 存到手机相册

**如果 X 只提示链接已复制，GIF 还没存到手机。请从第 2 步继续。** 下面的操作无需开启无障碍服务或悬浮球。

1. **在 X 里复制链接。** 打开含有 GIF 的公开原帖，长按动图，点「复制 GIF 链接」。找不到这一项时，点原帖的分享按钮，选择「复制链接」。
2. **回到 XGIF。** 点首页上方的「粘贴保存」，再点「粘贴链接选格式」。XGIF 会读取刚复制的链接，期间请勿复制其他内容。
3. **选择 GIF 格式。** 点「高清 GIF」或「轻量 GIF」。如果同一帖子里有多张动图，按提示选择要保存的那一张。选「原始 MP4」会得到视频文件。
4. **等到保存成功。** 保持保存窗口打开，等待下载和转换。看到「已保存到相册」后，点「查看」即可打开动图，也可以在手机的 `Pictures/XGIF` 文件夹中找到它。

<p>
  <img src="docs/paste-zh.png" width="248" alt="第 2 步，在粘贴保存页点粘贴链接选格式">
  <img src="docs/format-zh.png" width="278" alt="第 3 步，选高清 GIF 或轻量 GIF">
</p>

经常保存动图时，可在「粘贴保存」页点「添加到控制中心」。以后复制链接后，下拉控制中心点「粘贴存 GIF」，直接从第 3 步继续。

## 可选功能 · 在 X 里长按调出保存菜单

公开的 Alpha 6 会尝试复制链接并打开保存窗口。[Alpha 7 测试版](docs/lab.md#alpha-7-测试版)改为在 X 上方短暂读取新链接，随后在后台保存，进度条上的 × 可取消。不同手机和 X 版本的表现可能不同。**如果只复制了链接，没有出现下载进度，请回到 XGIF，按上面的第 2 至 4 步完成保存。** 如果已开始下载，等待结果即可，无需再粘贴。

1. 打开 XGIF，在「长按直存」点「开启直存服务」。阅读权限说明，在系统无障碍设置中启用「XGIF · 画面长按」。
2. 回到 XGIF，点「开启悬浮球和直存」，再点「打开 X」。
3. 在帖子里长按 GIF。全屏时，等四个角标出现，在框内按住画面约半秒。若看不到角标，先轻点播放器唤出控件。
4. 在 XGIF 菜单里选「高清 GIF」或「轻量 GIF」。复制链接会**覆盖剪贴板原有内容**。若出现动图列表，选中目标，等到「已保存到相册」。

<img src="docs/hold-zh.png" width="392" alt="全屏时在四角标记内按住 GIF">

以上图片为测试环境渲染。**轻点悬浮球只切换暂停和恢复**，紫色代表开启，灰色代表暂停。可拖到屏幕边缘。框内轻点会切换播放控件，滑动请从框外开始。

应用默认跟随系统。在首页点「语言」可选择简体中文、繁體中文、English、日本語、한국어、Español、Русский、Français 或 العربية。X 自己的菜单文字由 X 的语言设置决定。

## 退出后怎样保持可用

直存服务在独立进程中运行，没有计时限制。关闭主界面会保留开关选择。悬浮球只在 X 前台出现。系统重新连接服务时，XGIF 会恢复上次的开启或暂停状态。

- **等待系统重连** 表示系统里仍有授权。若持续未连接，点「后台运行说明」，检查手机的自启动、后台活动和电池限制。
- **等待开启** 时请查看系统无障碍设置。若系统已关闭开关，需手动重新授权。XGIF 无法自行授予权限。
- **未弹出保存菜单** 时，手动复制原帖链接，按页首的流程保存。也可以从 X 的分享菜单把帖子发给 XGIF。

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
