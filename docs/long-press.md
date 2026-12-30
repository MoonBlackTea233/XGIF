# 免 Root 长按 GIF 的真机验证

手机用户可以直接安装[XGIF](lab.md)进行测试。以下是供开发者使用的另一种实验，需要电脑和 ADB，与发布包分开运行。

**长按事件还有待真机验证。** 正常保存请从 [X 帖子分享菜单](https://help.x.com/en/using-x/share-a-post)中选择 XGIF。下面的实验只检查 Android 能否观察到一次长按，不会下载文件或改变 X 的界面。

## 三个需要分别验证的问题

| 问题 | 判断依据 |
| --- | --- |
| 长按时有事件吗？ | [TYPE_VIEW_LONG_CLICKED](https://developer.android.com/reference/android/view/accessibility/AccessibilityEvent#TYPE_VIEW_LONG_CLICKED) 表示控件报告了一次长按。X 自行处理手势时可能不会发出这个事件。 |
| 能定位按中的 GIF 吗？ | 事件类型和包名不包含媒体地址、帖子 ID 或媒体序号。即使每次都收到事件，也还需要能明确指向该动图的数据，例如用户通过[系统分享](https://developer.android.com/training/sharing/receive)交给 XGIF 的帖子链接。若有多个候选项，仍需用户选择。 |
| 能把选项加到 X 自己的菜单吗？ | [Android 菜单机制](https://developer.android.com/develop/ui/views/components/menus)要求宿主主动加载第三方操作。尚未找到 X 对 GIF 长按菜单开放的扩展接口。其他应用自己画出的悬浮窗也不能证明原菜单可扩展。 |

## 在测试机上运行

仅开发者需要安装测试 APK。使用已授权 USB 调试的 Android 测试机，安装[官方 X](https://play.google.com/store/apps/details?id=com.twitter.android)（`com.twitter.android`）。在项目根目录用 PowerShell 构建并安装同一套调试包。

```powershell
adb devices
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

先在手机上打开要测的公开帖子。每轮执行一次以下命令，等待约 3 秒，手动完成一次操作，保持屏幕亮起直至命令结束。示例观察 20 秒，最长 60 秒。

```powershell
adb shell am instrument -w -e seconds 20 io.github.xgif.test/io.github.xgif.LongPressProbe
```

测试通过 [UiAutomation](https://developer.android.com/reference/android/app/UiAutomation) 临时观察事件，只按包名和事件类型计数。无需开启常驻无障碍服务。不要把完整事件、账号、链接或截图贴到问题报告里。

## 记录与判读

记录机型、Android 版本和 X 版本。每个场景重复三轮，逐次记录输出的 `longClicks` 和 X 原菜单是否出现。测试程序报错或没有计数时记为“未测”，不要填 0。

| 场景 | 第 1 轮 | 第 2 轮 | 第 3 轮 | 原菜单表现 |
| --- | --- | --- | --- | --- |
| 时间线长按 GIF | | | | |
| 帖子详情长按 GIF | | | | |
| 全屏长按 GIF（如支持） | | | | |
| 长按静态图 | | | | |
| 长按普通视频 | | | | |
| 轻点 GIF | | | | |
| 只滚动列表 | | | | |

- GIF 每轮都得到 1，且其他操作都为 0，才值得继续研究该版本上的触发条件。测试环境有[跨应用观察能力](https://developer.android.com/reference/android/app/Instrumentation#getUiAutomation(int))，结果不能外推到普通 APK。
- GIF 场景始终为 0，只能说明本次没有观察到相应事件。若普通图片也有计数，单凭事件会误判。两种情形都应保留明确的分享入口。
- 只有在能可靠定位所选 GIF、且 X 提供相应菜单接口后，才可声称支持在官方 X 内长按保存。

测完可用 `adb uninstall io.github.xgif.test` 移除测试包，保留主应用。
