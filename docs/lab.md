# XGIF 使用指南

适用于 Android 10 及以上的官方 X 客户端。无需 Root、电脑、修改 X 或额外脚本。APK 包名为 `io.github.xgif.lab`，可与普通版共存。同一签名的 Lab 5 可以直接覆盖安装。

## 开启和使用

1. 打开「XGIF」的「长按直存」。若显示「等待开启」，点「开启直存服务」，查看权限说明后在系统无障碍设置中启用「XGIF · 画面长按」。
2. 回到 XGIF，点「开启悬浮球和直存」，再点「打开 X」。首页的「语言」可在九种界面语言和跟随系统之间切换。
3. **帖子正文**　长按 GIF，出现 X 原生动图菜单时，XGIF 会在上方显示保存选项。
4. **全屏播放**　进入全屏，看到「XGIF · 长按保存」和四个角标后，直接在标记内的 GIF 画面上按住约半秒。若尚未出现标记，先轻点画面显示播放器控件。长按悬浮球没有保存操作。
5. 选择高清 GIF、轻量 GIF 或原始 MP4。选定后会复制链接并**覆盖原剪贴板内容**，前台窗口读取新链接并开始保存。若同帖有多张动图，还需选择目标。取消或忽略弹窗不会自动复制。

<img src="hold-zh.png" width="392" alt="全屏长按区示意，角标内按住半秒">

<img src="ball.png" width="160" alt="左侧为开启状态的紫色悬浮球，右侧为暂停状态的灰色悬浮球">

- **轻点悬浮球**切换紫色开启和灰色暂停。**拖动**换位置，松手吸附到屏幕边缘。球只在 X 前台时使用，检测到切换应用时收起。
- **暂停直存**保留灰色悬浮球，停止识别 X 菜单。**隐藏悬浮球并停止识别**会移除球并清除记住的开关状态。彻底撤销授权请在系统无障碍设置中关闭服务。
- 已移除两分钟倒计时。系统中断只取消本次操作，应用不会主动关闭无障碍服务。重新连接时恢复用户选择。系统仍可能限制后台运行或撤销权限。

<p>
  <img src="viewer-zh.png" width="270" alt="长按直存设置">
  <img src="sheet-zh.png" width="266" alt="选择动图格式">
</p>

以上截图为测试环境渲染。全屏示意图使用纯色背景展示标记范围。全屏播放时，标记内轻点会触发一次播放器轻点。滑动或多指触摸会取消长按，标记内开始的滑动不会转交给 X。请从标记外开始滑动，或轻点球暂停来恢复所有原生手势。实际显示和识别效果取决于 X 版本、语言、安卓系统及厂商设置。

## 关闭主界面后

直存服务由 Android 绑定，在单独的进程中运行。离开 X 时球会收起，退出 XGIF 首页不会清除开关。系统重连服务后恢复上次的选择，解锁后也会重新检查前台。

- 「等待系统重连」表示系统仍记录了授权。若持续未连接，请点「后台运行说明」，检查应用的后台运行、电池限制和自启动设置。
- 「等待开启」时请检查系统无障碍开关。若权限被手机系统撤销，须由本人重新开启。
- 「已暂停直存」时请点灰色悬浮球或在 XGIF 中重新开启。

## 转换与保存

GIF 写入 `Pictures/XGIF`，原始视频写入 `Movies/XGIF`。支持 32 MiB 以内的输入，转 GIF 时最长 30 秒，输出上限 48 MiB。系统取帧失败或只得到重复静帧时，应用改用独立的 [JCodec](https://github.com/jcodec/jcodec) 0.2.5 在本机解码 H.264。若仍失败，再通过 MediaExtractor 和 MediaCodec 顺序解码。JCodec 以 BSD 两条款授权，许可文本位于 APK 内的 `assets/JCodec-LICENSE.txt`。仍无法转换或超出转换限制时，可点「保存原始 MP4」保留下载好的视频，不会自动替换格式。原片仍在手机缓存中时无需重新下载。

## 常见问题

| 现象 | 如何判断 |
| --- | --- |
| 没有悬浮球 | 回到「长按直存」检查无障碍连接和开关。确认使用的是官方 X，球会在离开 X 时隐藏。 |
| 全屏未弹出选项 | 确认紫色开关已开启。轻点画面显示返回和分享等控件，等待角标再长按 GIF。无法识别当前 X 的全屏控件时不会显示长按区。若系统分享面板替代了 X 菜单，请手动分享至 XGIF。 |
| 识别菜单有计数，弹出选项为 0 | 检查下方是否有窗口创建失败提示。 |
| 弹出选项有计数，取得链接为 0 | 确认已选格式。查看提示，区分菜单变化、没有可用的复制选项、前台窗口受限、剪贴板过期或链接格式不支持。 |
| 取得链接有计数 | 已交给下载器。下载、转换和写入相册结果以保存窗口为准。 |

如三种解码均失败，提示末尾的 R、J、C 依次对应系统取帧、JCodec、MediaCodec，数字为已取样帧数。反馈时请附上手机系统、X 版本、使用场景、三个计数和错误提示。无需发送账号或剪贴板内容。粘贴保存、控制中心快捷设置及预览保存仍可独立使用，无需无障碍权限。

## 隐私和边界

- 此服务有读取屏幕控件和执行操作的能力。只订阅 `com.twitter.android` 的界面和长按事件，核对前台包名，按需在本机检查 X 控件。暂停时只检查包名以控制球的显隐。不会截图、录屏、上传或记录界面文字。
- 保存菜单使用 Android [无障碍浮层](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY)。长按区会在本机处理区内触摸，轻点时程序会通过无障碍服务在经过检查的播放器中央[执行一次轻点](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#dispatchGesture(android.accessibilityservice.GestureDescription,%20android.accessibilityservice.AccessibilityService.GestureResultCallback,%20android.os.Handler))。选择格式后，程序复查原窗口和目标控件。若控件刚隐藏，会尝试点一次播放器恢复控件，再通过 X 的分享菜单复制链接。不能确认时停止。不点击联系人、其他应用和系统分享目标。
- 服务不监听剪贴板。选格式后的前台保存窗口根据[复制时间](https://developer.android.com/reference/android/content/ClipDescription#getTimestamp())检查新链接，等待最多 4 秒。时间戳无法证明写入来源，请勿同时复制其他链接。支持单条 HTTPS 的 X 或 Twitter 帖子链接、指定的 `video.twimg.com/tweet_video/…mp4` 直链。
- 帖子链接只提交帖子编号给第三方 [FxTwitter](https://github.com/FxEmbed/FxEmbed)，直链跳过查询。媒体从 `video.twimg.com` 下载，在本机转换。请仅保存有权使用的公开内容。

## 构建

使用 JDK 17、Android SDK 36，在仓库根目录运行以下命令。

```powershell
.\gradlew.bat :app:assembleLab :app:testLabUnitTest
```

安装包在 `app/build/outputs/apk/lab/app-lab.apk`，使用本地调试签名。普通版没有无障碍服务。自动化测试使用模拟的 X 控件和剪贴板，实际 X 控件、设备解码器、窗口切换和相册写入需真机验证。
