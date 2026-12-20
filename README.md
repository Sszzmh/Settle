# Settle

**Settle** 是一款面向 Android 的极简学习专注工具——选好时长、勾选允许使用的学习应用、点击开始，把手机变成一张只放必备文具的安静书桌。

## 核心特性

- **纯白名单、不设上限**：自动记忆上次勾选的学习应用并随时可修改；专注期间仅开放白名单应用，其余普通应用默认受限。
- **解锁即见倒计时 + 专属应用启动台**：专注期间锁屏解锁或返回桌面，自动回到 Settle 倒计时页面；直接在倒计时页内点开白名单学习应用，且不遮挡白名单应用及其悬浮窗、输入法与系统弹窗。
- **两条不可触碰的通信底线**：
  - **系统电话与紧急呼叫** 100% 畅通；
  - **微信 / QQ 语音与视频来电及通话界面**精细放行（即使微信 / QQ 不在白名单内，日常聊天与朋友圈被拦截，但来电一定能接听）。
- **克制自律机制**：无暂停/继续；每自然月仅提供 **3 次** 提前结束机会，守住专注底线。
- **高级感中性视觉与自定义设置**：
  - 主界面提供 4 套克制配色（暖纸、极简白、深邃黑、冷石）自由切换；
  - 专注倒计时页内置 4 套精选低饱和背景（深岩、光影、雾岚、暖石），并可在设置页从手机相册自选背景图（专注进行中锁定不支持修改自定义壁纸以防分心）；
  - 支持倒计时页屏幕常亮、完成震动提醒与月度提前结束额度查看。
- **单调时钟防篡改与重启恢复**：基于 `SystemClock.elapsedRealtime()`、`specialUse` 前台服务、通知栏原生 Chronometer 零耗电倒计时与 `AlarmManager` 精准结束。
- **一站式权限与国产四大厂商向导**：针对小米 (HyperOS/MIUI)、OPPO/一加 (ColorOS)、vivo/iQOO (OriginOS)、华为/荣耀 (HarmonyOS/MagicOS) 提供一键跳转设置引导。

## 技术栈

- **语言与 UI**：Kotlin + Jetpack Compose + Material 3
- **持久化**：Jetpack DataStore + Room
- **系统集成**：`AccessibilityService`（本地包名与通话窗口识别）+ `specialUse` Foreground Service + `AlarmManager` + `<queries>`（拒绝 `QUERY_ALL_PACKAGES`）

## 本地构建

需要 JDK 17+ 与 Android SDK 35：

```bash
./gradlew assembleDebug
./gradlew assembleRelease
```

构建产物位于 `app/build/outputs/apk/`。
