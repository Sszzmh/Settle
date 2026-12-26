# Settle

**Settle** 是一款面向 Android（minSdk 26 / targetSdk 35）的极简、零联网、零广告学习专注工具——选好时长、勾选允许使用的学习应用、点击开始，把手机变成一张只放必备文具的安静书桌。

> 纯本地运行，无账号、无追踪、无网络权限，不上传任何应用列表或屏幕内容。

---

## 核心特性

- **纯白名单、不设上限**：自动记忆上次勾选的学习应用并随时可编辑；专注期间仅开放白名单应用，桌面、多任务最近列表及未授权第三方应用均默认拦截。
- **无状态 `UsageStats` + 悬浮窗守护引擎（免无障碍、永不报故障）**：专注期间由 `FocusForegroundService` 驱动 `UsageStatsFocusGuard` 读取前台包名/类名，切到非白名单应用、桌面或多任务时立刻弹出全屏 `TYPE_APPLICATION_OVERLAY` 护盾并拉回倒计时页；权限一次授予永久有效，彻底摆脱国产 ROM 后台清理导致无障碍显示「此服务出现故障」的问题（无障碍降级为可选分屏增强）。在倒计时页内一键启动白名单学习应用，不遮挡输入法与白名单应用自身悬浮窗。
- **两条不可触碰的通信底线**：
  - **系统电话与紧急呼叫** 100% 畅通；
  - **微信 / QQ / TIM 语音与视频来电及通话界面**精细豁免（即使微信/QQ 不在白名单内，日常聊天与朋友圈被拦截，但音视频来电可正常接听）。
- **克制自律机制**：无暂停/继续；每自然月仅提供 **3 次** 提前结束机会，守住深度自习底线。
- **低噪高级视觉与个性化设置**：
  - 4 套克制主界面配色（暖纸、极简白、深邃黑、冷石）；
  - 4 套低饱和内置专注壁纸（深岩、光影、雾岚、暖石）+ 相册自定义壁纸（自动按屏幕分辨率缩放为轻量 WebP，专注进行中锁定不支持修改以防分心）；
  - 支持倒计时页屏幕常亮、完成柔和震动提醒、历史专注统计与今日专注时长跨零点自动重置。
- **单调时钟防篡改与重启恢复**：基于 `SystemClock.elapsedRealtime()`、`specialUse` 前台服务、通知栏原生 Chronometer 倒计时与 `AlarmManager` 精准结单。

---

## 版本演进记录（Changelog）

| 版本 | 发布日期 | 核心主题 | 关键更新内容 | 安装包 |
| :--- | :--- | :--- | :--- | :--- |
| **v1.0.0** | 2026-12-20 | 极简专注初版发布 | • 搭建核心架构：Kotlin + Jetpack Compose + Material 3 + DataStore + Room<br/>• 实现无上限纯白名单、专属学习应用启动台、月限 3 次提前结束<br/>• 实现系统电话与微信/QQ 音视频通话豁免<br/>• 实现单调时钟计时、`specialUse` 前台服务、`AlarmManager` 精准结单与重启恢复<br/>• 内置小米/OPPO/vivo/华为荣耀四大国产厂商权限引导向导 | 已归档 |
| **v1.1.0** | 2026-12-20 | 设置体系与国产 ROM 兼容 | • 新增独立「设置」页与 4 套克制主界面配色（暖纸 / 极简白 / 深邃黑 / 冷石）<br/>• 支持相册自定义专注壁纸，并在专注进行中锁定相册入口防分心<br/>• 新增「倒计时页屏幕常亮」「专注完成震动提醒」开关与月度额度展示<br/>• 修复国产 ROM 关联启动/防拉起安全弹窗被误拦截的问题 | 已归档 |
| **v1.2.0** | 2026-12-21 | 铁壁锁机防逃逸加固 | • 引入全屏原生无障碍护盾浮层（`TYPE_ACCESSIBILITY_OVERLAY`），彻底解决 Android 14/15 与国产 ROM 静默拦截后台 `startActivity`（BAL 限制）导致的逃逸问题<br/>• 新增息屏解锁强制回倒计时锁（`ACTION_SCREEN_OFF` / `ACTION_USER_PRESENT`）<br/>• 支持 `TYPE_WINDOW_STATE_CHANGED \| TYPE_WINDOWS_CHANGED` 双事件与分屏/小窗多窗口逃逸检测 | [Settle-v1.2.0-release.apk](release/Settle-v1.2.0-release.apk) (3.14 MB) |
| **v2.0.0** | 2026-12-22 | **底层架构 100x 效能重构 & 稳定性根治** | • **空闲态零唤醒零 IPC**：非专注态通过运行期 `setServiceInfo(eventTypes = 0, flags = 0)` 让 SystemServer 零事件投递，彻底移除永久 750ms Watchdog，根治 vivo/OriginOS 等国产系统省电引擎反复关闭无障碍开关<br/>• **根治点开启专注白屏卡顿与未生效 Bug**：合并为单次原子 DataStore 落盘 + Application 级非可取消作用域 + `Mutex` 并发状态机 + 确定性三态根容器（彻底消除双写旧 `IDLE` 覆写、`viewModelScope` 取消、`NavHost.popUpTo(0)` 露白底与主线程扫包卡死）<br/>• **热路径 0 Binder IPC**：缓存开机 `BOOT_COUNT`、合并单次 `getWindows()`、`WhitelistPolicy` 全后台异步刷新并修复无图标系统包放行漏洞、前台服务改为单次精准 `delay(remaining)` 替代 5s/1s 轮询<br/>• **UI 零卡顿重组隔离**：移除全局 500ms Ticker，拆出 1Hz 整秒对齐叶子倒计时组件；全数据模型 `@Immutable` 化；冷启动不再扫全机 200+ 图标，改为 4MB 异步 `AppIconCache` + 按需采样 `BackdropImageLoader`<br/>• **极简瘦身**：移除 `coil-compose`（含 OkHttp3）与 `material-icons-extended`，Room 增加 `endedAtWallMs` 索引（Schema v2 自动迁移），修复今日统计跨午夜不归零，APK 体积直降 **43.8%** | [Settle-v2.0.0-release.apk](release/Settle-v2.0.0-release.apk) (1.76 MB) |
| **v2.1.0** | 2026-12-25 | **无障碍解耦重构 & 完成页防误触** | • **无状态 `UsageStats + 悬浮窗` 主守护引擎**：新增 `UsageStatsFocusGuard`（基于 `PACKAGE_USAGE_STATS` AppOps 权限），将锁应用核心守护从易被系统杀进程打入 `mCrashedServices`（「此服务出现故障」）的 `AccessibilityService` 彻底解耦；空闲态 0 服务 0 轮询，进程被后台清理后权限永不失效，锁应用、白名单、桌面拦截、息屏解锁拉回与微信/QQ 音视频通话豁免 100% 保持<br/>• **权限向导瘦身**：必选项改为「应用使用情况访问 + 悬浮窗 + 通知」，移除无障碍必选门禁与受限设置冗长提示，无障碍降级为可选分屏增强<br/>• **完成页与首页防误触双保险**：将专注完成页「返回首页」按钮居中上移至文案下方，与首页底部全宽「开始专注」按钮物理错位 160dp+，并增加完成页单次点击锁与返回首页 800ms 启动冷却，彻底杜绝连点误触开启新一轮专注 | [Settle-v2.1.0-release.apk](release/Settle-v2.1.0-release.apk) (1.76 MB) |
| **v2.1.1** | 2026-12-25 | **修复前台守护服务启动 1ms 自停致命 Bug** | • **根治 `FocusForegroundService` 热启动自杀 Bug**：修复 `FocusSessionManager.awaitInitializedSnapshot()` 误返回 `CompletableDeferred` 冻结的初次 `IDLE` 快照，导致前台服务在开启专注 1ms 后即调用 `stopSelf()`、`UsageStatsFocusGuard` 未启动及通知栏倒计时闪退的问题<br/>• **增强 `UsageEvents` 增量采样窗口**：将轮询周期微调至 `350ms`、增量重叠窗口放宽至 `1500ms`，进一步提升切出拦截响应可靠性 | [Settle-v2.1.1-release.apk](release/Settle-v2.1.1-release.apk) (1.76 MB) |
| **v2.1.2** | 2026-12-26 | **修复退出白名单后无法自动返回专注页问题** | • **新增 `ForegroundUsageTracker` 前台退出状态机**：同时消费 `ACTIVITY_RESUMED`、`ACTIVITY_PAUSED` 与 `ACTIVITY_STOPPED` 事件，解决国产 ROM 桌面与手势导航未上报 Launcher `RESUMED` 导致前台滞留在白名单包名、退出后无法返回且可打开非白名单应用的问题，同时通过 `className` 匹配与过渡宽限期避免白名单应用内切页误杀<br/>• **修复增量重叠窗口与旧事件重放**：不再误丢重叠窗口内晚刷盘事件，并在 Settle 恢复前台时推进时间下界防旧白名单事件覆写，支持墙钟回拨游标自愈<br/>• **加固拉回重试与会话状态一致性**：护盾展示期间增加节流自动拉回重试，修复 `FocusSessionManager` 初始 `IDLE` 快照竞态覆写 `RUNNING` 风险，并在 `MainActivity.onResume` 补拉前台守护服务 | [Settle-v2.1.2-release.apk](release/Settle-v2.1.2-release.apk) (1.76 MB) |

---

## v2.0.0 底层效能提升对比

| 指标维度 | v1.2.0 | v2.0.0 | 优化效果 |
| :--- | :--- | :--- | :--- |
| 空闲态（IDLE）无障碍主线程唤醒 | 每 `750ms` 永久轮询（**115,200 次/天**） | 事件挂起（**0 次/天**） | **> 1000x（彻底归零）** |
| 空闲态系统跨进程无障碍事件投递 | 全天持续接收全系统窗口变动 | 运行期 `setServiceInfo(0)` 系统侧短路（**0 次**） | **> 1000x（彻底归零）** |
| 前台服务 45 分钟到期巡检唤醒 | 每 `5s / 1s` 轮询（**550+ 次**） | 单次精准 `delay(remaining)`（**1 次**） | **500x+** |
| 专注态单次判定 Binder IPC 开销 | 6~15 次 IPC + 每 60s 主线程扫包 | 缓存 `BOOT_COUNT` + 内存策略表 + 单次 `getWindows()` | **150x+ 降耗** |
| 专注页倒计时帧重组范围 | 每 `500ms` 根容器 + 整页 `FocusScreen` + `SideEffect` 重组 | 仅叶子倒计时文本/进度条 **1Hz** 整秒对齐重组 | **50x+ 缩减** |
| 品牌资源图解码内存 | `1280×1280` 裸解码（6.25 MB / 6.00 MB） | `192×192` / `256×256` 适配尺寸（0.14 MB / 0.25 MB） | **24x ~ 44x 降内存** |
| Release APK 体积 | `3.14 MB`（137 entries，含 OkHttp/Coil & 4 ABI） | **`1.76 MB`**（93 entries，纯原生零网络依赖） | **体积直降 43.8%** |

---

## 系统架构概览（v2.1.0）

```mermaid
flowchart TB
    SM["FocusSessionManager<br/>单源并发引擎 · Mutex · 原子 DataStore · BOOT_COUNT 缓存"]
    WP["WhitelistPolicy<br/>后台 IO 刷新 · 不可变内存快照 · 热路径 0 IPC"]
    FGS["FocusForegroundService + UsageStatsFocusGuard<br/>专注期主守护引擎：亮屏 380ms 增量 UsageEvents · 息屏挂起 · 全屏悬浮护盾"]
    ACC["FocusAccessibilityService（可选增强）<br/>不阻塞启动 · 非专注期零唤醒 · 可选用于分屏多窗口补充"]
    UI["SettleAppRoot (确定性三态容器)<br/>1Hz 叶子倒计时 · 完成页空间错位 + 800ms 冷却 · 异步 AppIconCache"]

    SM -->|RUNNING 启停 + 单次挂起 + AlarmManager| FGS
    SM -->|可选增强| ACC
    SM -->|StateFlow| UI
    WP -->|O(1) 内存决策| FGS
    WP -->|O(1) 内存决策| ACC
```

---

## 国产机型权限与保活建议（vivo / OriginOS、小米 / HyperOS 等）

v2.1.0 起已默认切换为无状态 **`UsageStats`（应用使用情况访问）+ 悬浮窗** 主守护引擎，**无需开启无障碍服务**，即便非专注期进程被系统后台清理，下次打开依然直接就绪、永不出现「此服务出现故障」。首次使用建议按向导完成以下一次性配置：

1. 在应用内「权限与守护向导」中开启 **应用使用情况访问、悬浮窗、通知、精准闹钟**；
2. 点击向导底部 **后台弹出/自启动** 与 **电池无限制**，开启「允许自启动」与「后台弹出界面」，并将电池策略设为「允许后台高耗电 / 无限制」，确保专注进行中锁屏解锁可第一时间拉回倒计时页。

---

## 本地构建与测试

环境要求：JDK 17+（推荐 JDK 21）与 Android SDK 35。

```bash
# 运行单元测试
./gradlew testDebugUnitTest

# 构建 Debug / Release APK
./gradlew assembleDebug
./gradlew assembleRelease
```

构建产物位于 `app/build/outputs/apk/`，历史与最新正式安装包均归档在 `release/` 目录：
- `release/Settle-v2.1.2-release.apk`（推荐）
- `release/Settle-v2.1.1-release.apk`（历史版本保留）
- `release/Settle-v2.1.0-release.apk`（历史版本保留）
- `release/Settle-v2.0.0-release.apk`（历史版本保留）
- `release/Settle-v1.2.0-release.apk`（历史版本保留）

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
