# Android 极简学习专注 App：正式开发前产品与技术深度调研报告

> **文档定位**：本报告面向正式立项与工程落地（可直接作为 PRD 与技术架构蓝本移交 Antigravity 等开发工具拆解任务）。
> **调研基准**：Android 11（API 30）至 Android 16/17（API 36/37），时间基准为 2026 年 12 月，覆盖 AOSP/Pixel 与主流厂商 ROM（Xiaomi HyperOS、Samsung OneUI、OPPO ColorOS、vivo OriginOS、Huawei/Honor MagicOS）。
> **结论分级标注**：`[已证实]`（官方文档/API/竞品实证）、`[尚待真机验证]`（受厂商 ROM 或商店审核策略影响，需在 Phase 0 真机实测）、`[普通 Android 不可行]`（无 Root / 非企业 Device Owner 设备无法做到）。

---

## 1. 产品定位与核心需求

### 1.1 第一性原理拆解
学生在手机上无法专注的本质原因不是“缺少任务管理系统或种树激励”，而是**注意力切换摩擦过低**：解锁手机后，肌肉记忆会在 2 秒内打开短视频、社交或游戏应用。市面上绝大多数专注 App 把简单问题做复杂了——要求用户维护多套黑名单/白名单、配置定时规则、建立任务树、参加自习室，导致**“开始一次专注的启动成本”本身就成了拖延借口**。

因此，本产品的核心定位非常明确：
- **一句话定位**：一款为 Android 普通手机打造的**纯白名单极简学习专注工具**——选时间、选允许的应用、点开始，把手机变成一张“只放必备文具的考场书桌”。
- **目标场景**：30–120 分钟的单次高专注学习冲刺（自习、刷题、读论文、背单词、听网课），而非全天 24 小时家长管控或复杂习惯养成平台。
- **核心价值闭环**：
  1. **极低启动摩擦**：首次配置完权限后，日常开启一次专注只需 2–3 次点击（10 秒内）。
  2. **纯白名单“默认封闭”**：只选本次允许使用的 2–5 个学习应用（如词典、PDF、Anki、计算器），其余所有普通第三方应用及新安装应用默认受限。
  3. **可靠倒计时与无打扰切换**：主界面呈现大尺寸清晰倒计时；切入白名单应用学习时绝不遮挡画面；切入非白名单应用时快速拦截并引导返回专注。
  4. **自动恢复与零负担结束**：倒计时结束自动解除所有限制，给出克制的完成反馈并留存极简记录。

---

## 2. 极简交互方案与产品功能边界

### 2.1 为什么“只保留白名单”是最符合直觉的方案？
从信息论与操作成本看，普通学生手机通常安装 **60–120 个应用**，但单次学习真正需要用到的应用只有 **2–5 个**（甚至 0 个）：
- **黑名单模式**：需要从 100 个应用里挑出 40 个娱乐/社交应用，且一旦新下载了小众应用或用浏览器/小程序绕道，就会漏拦。
- **双名单（黑名单+白名单）模式**：用户每次开始前都要思考“我现在处于哪种模式？这个应用到底在允许列表还是禁止列表？”，认知负荷倍增。
- **纯白名单模式（推荐）**：只做减法不做加法。选 3 个学习工具比勾选 50 个娱乐软件快一个数量级，且天然具备**“默认拒绝（Default Deny）”**的安全性。

### 2.2 纯白名单模式的隐藏痛点与兜底边界
纯白名单并非没有风险，竞品（AppBlock、Freedom、番茄ToDo）的用户差评暴露了两个致命坑，必须在设计期兜底：
1. **系统基础能力被误拦导致“变砖/失联”**：若直接拦截所有未勾选包名，用户将无法接打电话、无法弹出输入法打字、无法查看锁屏/通知栏或点击系统授权弹窗。
   - **解法**：内置不可取消的**“系统安全隐式豁免层”**（电话/紧急呼叫、输入法、SystemUI、默认桌面、权限控制器），对用户透明但无需用户手动勾选。
2. **中途漏选必备学习应用引发“锁死恐慌”**：例如开始 60 分钟专注后，发现忘了把“欧路词典”或“计算器”加进白名单。如果完全不允许修改，用户被迫提前结束整次专注；如果毫无门槛就能加，用户会顺手把抖音加进去。
   - **解法**：在专注页提供**“临时添加 1 个允许应用”救援入口**，但设置 **15 秒冷静等待倒计时**（仅限本次会话生效），兼顾容错与防冲动。

### 2.3 产品功能边界（严守极简）
| 维度 | 保留（核心闭环） | 坚决砍掉（防止膨胀） |
| :--- | :--- | :--- |
| **应用管理** | 单一“允许使用的应用”白名单 + 搜索 + 多选 + 一键清空 + 记忆上次选择 | 独立黑名单、多套复杂情景规则、网址/关键词拦截、按日限额 |
| **计时交互** | 常用时长快捷芯片（25/45/60/90 分钟）+ 自定义时长 + 开始/暂停/继续/提前结束 | 复杂番茄钟循环配置、多阶段日程表、正计时与倒计时混排 |
| **专注展示** | 大号剩余时间、动态进度环、专注状态与预计结束时间、系统通知栏原生倒计时 | 桌面强悬浮窗覆盖其他应用、种树/养宠物动画、白噪音商店 |
| **数据与社交** | 极简本地完成反馈与轻量历史记录（日期、时长、完成状态） | 账号登录、云同步、自习室、排行榜、打卡海报、积分/勋章体系 |

---

## 3. 竞品分析与差异化机会

### 3.1 主流 Android 竞品全维度对比矩阵（2026 年 12 月基准）

| 竞品 | 应用管理模型 | 开启 60 分钟自定义白名单专注的设置成本 | Android 拦截机制与可靠性 | 倒计时与白名单切换体验 | 核心差评与用户痛点 | 商业化 / 付费墙摩擦 | 来源 |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Forest** | 混合（深度专注用白名单，Time Guard 用黑名单） | **中高（白名单需付费）**：授无障碍+使用情况权限 → 订阅 Forest Plus → 配白名单 → 回首页设 60 分 → 开深度专注 → 开始 | `AccessibilityService` 检测前台；依赖后台保活，国产 ROM 易被杀 | 种树+倒计时主界面；切白名单不枯树；切非白名单弹窗提示“放弃” | 2025–2026 年全面转向 **Forest Plus 订阅制**引发老用户强烈不满；社区反馈白名单超 49 个应用会出 Bug；种树惩罚新鲜感易衰减 | 免费版含广告且**自定义白名单与暂停均锁在 Plus 订阅**（如美区 IAP $0.99–$59.99，老版买断 Pro 已停售） | [Google Play](https://play.google.com/store/apps/details?id=cc.forestapp) / [StudyDuo 2026](https://studyduo.app/blog/forest-app-premium) / [r/forestapp](https://www.reddit.com/r/forestapp/comments/1fjw4sq/forest_app_allow_list_bugged/) |
| **Stay Focused** | 混合/情景规则为主（默认黑名单） | **中高**：授无障碍+设备管理器+关电池优化 → 建规则/开番茄钟 → 在密密麻麻的限制项中配置 → 设 60 分 | `AccessibilityService` + Device Admin；官方文档坦言**无法可靠拦截分屏与后台**，在华为等机型甚至建议设为默认桌面 | 仪表盘/规则优先，非极简计时体验；三星等机型有小窗/锁屏绕过反馈 | **2026 年收回老用户“终身会员”授权**引发众怒；菜单层级极深、配置累赘；免费版含广告；小窗/分屏存在绕过漏洞 | 免费版含广告；IAP/订阅范围 $0.49–$99.99（基础订阅约 $3/月起） | [Google Play](https://play.google.com/store/apps/details?id=com.stayfocused) / [Stay Focused Docs](https://www.stayfocused.me/) / [r/digitalminimalism 2026](https://www.reddit.com/r/digitalminimalism/comments/1rbmakj/stay_focused_is_killing_lifetime_access_need_a/) |
| **AppBlock** | 混合/规则引擎（可手动切换黑/白名单） | **中高**：授无障碍 → 进 Quick Block → 下拉切换“黑名单→白名单” → 手动勾选电话/短信/学习应用 → 设 60 分 | `AccessibilityService`；配合严格模式较稳，但仍受厂商杀后台限制 | 工具/规则引擎风格，缺乏沉浸学习倒计时；官方明确警告需先短测以防误锁电话/地图 | 触发条件（地点/Wi-Fi/时段）过多导致新手迷失；免费版限制极严；误锁必要应用后退出成本高 | 免费版 Quick Block 仅限 **3 个应用**、3 个日程；付费约 **$4.99/月 或 $29.99/年**（另含买断） | [Google Play](https://play.google.com/store/apps/details?id=cz.mobilesoft.appblock&hl=gl) / [AppBlock Pricing](https://appblock.app/premium/) / [Allowlist Guide](https://appblock.app/how-to-allow-only-selected-apps-with-allowlist/) |
| **Freedom** | Android 端**仅黑名单优先**（纯白名单仅限桌面端） | **高**：注册登录账号 → 授无障碍（需解受限设置）+ 可选设备管理器 → 手动建黑名单 → 切 Sessions 设 60 分 | `AccessibilityService` + Device Admin（历史/网站拦截涉 VPN 耗电）；官方确认 **Android 17 高级保护模式会自动吊销无障碍权限** | 极简会话计时，无游戏化；锁定模式提供每周 1 次提前退出 | Android 端缺少纯白名单模式（易误封输入法）；VPN 耗电/网速争议；锁机模式需付费；Android 17 权限被系统收回风险 | 免费版支持 2 小时内手动会话；**锁定模式与定时需 Premium**（$8.99/月、约 $39.99/年或 $99.50–$199 买断） | [Google Play](https://play.google.com/store/apps/details?id=to.freedom.android2) / [Freedom Troubleshooting 2026](https://support.freedom.to/en/articles/4529927-freedom-for-android-troubleshooting) |
| **Android Digital Wellbeing（专注模式）** | **纯黑名单** | **中（入口深且无快捷倒计时）**：进系统设置 → 数字健康 → 专注模式 → 逐一勾选分心应用 → 手动开启（无一键“专注 60 分钟”） | **系统级特权（Android 9+）**，Pixel 上极稳定；但在三星及国产 ROM 上严重碎片化 | **无大号倒计时界面**；图标变灰 + 通知栏常驻“休息 5/15/30 分钟”与“立即关闭”按钮 | **一键就能绕过**（通知栏直接点暂停/关闭）；没有“专注 N 分钟”按钮；新装应用默认不拦；三星/国产机体验割裂 | 100% 免费内置 | [Pixel Support](https://support.google.com/pixelphone/answer/9137850?hl=en) / [Mindova 2026](https://www.mindova.app/blog/digital-wellbeing-app) / [r/samsung](https://www.reddit.com/r/samsung/comments/1j2u1ls/modes_and_routines_is_inferiority_to_focus_mode/) |
| **番茄ToDo（学霸模式）** | **白名单优先**（学霸模式/定时锁机默认拦其余应用） | **中高（独立白名单付费+国产保活繁琐）**：配无障碍+悬浮窗+自启动/电池白名单 → 买季度卡开独立白名单 → 建待办 → 开学霸模式 | `AccessibilityService` + 悬浮窗 + 保活引导；国产机针对性适配强，但锁机强度属中高（仍依赖无障碍存活） | 番茄钟+翻页时钟；切白名单不断计时；但主界面塞满自习室、待办文件夹、数据海报 | **功能严重堆砌（“功能太杂”）**；单个待办独立白名单锁在**季度卡 VIP**；后台无障碍被杀后偶发锁机失效或数据异常 | 基础番茄钟免费；独立白名单与高级统计需**季度卡/会员**（2026 实时人民币标价未公开索引） | [Downza 教程](https://m.downza.cn/xy/7315.html) / [CSDN 分析](https://www.csdn.net/detail/webblog_52121919/86989) / [少数派](https://sspai.com/post/60437) |
| **ScreenZen** | **黑名单 + 延迟摩擦**（非白名单专注计时） | **低–中**（面向习惯减速而非 60 分钟锁机）：选分心应用设打开等待（10s→30s） | `AccessibilityService`（2026 年 11 月更新专门修复了小窗/分屏拦截） | **无学习倒计时层**；打开娱乐软件时弹出温和等待提示 | 非硬拦截，意志力弱时等完 10 秒继续刷；缺少“开启一段 60 分钟学习”的仪式感与计时器 | **完全免费 / 自愿打赏**（口碑极佳） | [Google Play](https://play.google.com/store/apps/details?id=com.screenzen) / [Kohru 2026](https://www.kohruapp.com/blog/screenzen-app-review) |
| **Lock Me Out** | 混合（明确分黑名单、白名单、仅锁屏 3 种模式） | **中高（极客配置密度）**：授无障碍+设备管理器+按 dontkillmyapp 配白名单 → 建一次性锁定 → 选白名单 → 配防篡改 | `AccessibilityService` + Device Admin 防篡改；Reddit 公认 Android 最难绕过工具之一 | 偏强硬锁机工具，UI 老旧，缺乏克制优雅的学习倒计时体验 | 界面陈旧、上手门槛高；免费版限制锁定次数与应用数；缺少桌面小组件 | 免费版有限制；高级版约 $2.40/月起（解锁无限规则与防篡改） | [Google Play](https://play.google.com/store/apps/details?id=com.teqtic.lockmeout&hl=zh) / [Kidsee 2026](https://www.kidsee.app/blog/best-app-to-block-apps/) |
| **Opal（Android 版，2025.07 上线）** | 黑名单为主（可设“全部应用除常驻允许外”） | **中**：过强引导付费墙 → 授无障碍（Android 14+）→ 建 Rule 设 60 分 | `AccessibilityService` + 后台监控；官方在 Play 评论区频繁指导用户开厂商自启动 | 视觉精致、含 Focus Score，但 v4.0 改版一度移除自定义列表引发混乱 | **天价订阅（$99.99/年）与激进付费墙**；2026 年 Reddit 实测吐槽**严重耗电**；统计“节省时间”注水 | 免费版仅限 3 条规则；Opal Pro **$19.99/月、$99.99/年或 $399 买断** | [Google Play](https://play.google.com/store/apps/details?id=com.withopal.opal) / [r/nosurf 2026](https://www.reddit.com/r/nosurf/comments/1r0hjaq/i_tested_opal_screen_time_app_for_two_weeks_heres/) |

### 3.2 为什么用户不直接用 Android 自带的专注模式（Digital Wellbeing）？
1. **黑名单逻辑先天漏风**：用户装了 80 个软件，必须手动一个个勾选分心软件；只要新下载一个软件，默认放行。
2. **绕过成本为零**：下拉通知栏点一下“休息 5 分钟”或“关闭”即可直接刷手机，毫无心理阻力。
3. **缺少“限时冲刺”交互**：系统专注模式是开关/日程逻辑，藏在系统设置深处，没有“点开 App → 选 60 分钟 → 大号倒计时”的专注仪式感。
4. **机型严重碎片化**：三星 OneUI 用 Modes & Routines 替代了 Pixel 专注模式；国内 HyperOS、ColorOS（禅定模式）、OriginOS 各自为政，有的直接阉割了白名单，有的锁死后连词典和 PDF 都用不了。

### 3.3 真正的差异化切入点（不堆功能、直击痛点）
现有市场呈现明显的**两极分化**：一端是极其臃肿且订阅昂贵（$30–$100/年）的“全能规则引擎”（Stay Focused、AppBlock、Opal、番茄ToDo），另一端是过于软弱或碎片化的系统自带工具。本产品的真实机会在于：
1. **极速纯白名单体验**：首页即全部（时间 + 白名单 + 开始），内置“系统安全豁免层”，10 秒内进入 60 分钟学习。
2. **把核心白名单做到无付费墙/低心理负担**：避开 Forest Plus 和番茄ToDo 季度卡把“白名单”锁在付费墙后的恶评。
3. **专为 Android 现实痛点设计的“防误锁救援”与“单页厂商保活向导”**：解决普通学生最怕的“忘了加词典”和“国产手机锁不住”。

---

## 4. Android 技术可行性分析（最高优先级）

> 本节严格区分**理论 API** 与**普通非 Root 消费级 Android 手机（Android 11–16）上的实际可用性**。

### 4.1 已安装应用枚举与包可见性（Android 11 / API 30+）
- **`<queries>` + `PackageManager.queryIntentActivities()` `[已证实]`**：
  - 从 Android 11（API 30）起，应用默认无法读取设备上所有已安装包名（[Package visibility filtering](https://developer.android.com/training/package-visibility)）。
  - 在 `AndroidManifest.xml` 中声明 `<queries>`，包含 `<intent>`：`ACTION_MAIN` + `CATEGORY_LAUNCHER`（[Declare package visibility needs](https://developer.android.com/training/package-visibility/declaring)），即可通过 `PackageManager.queryIntentActivities()` 准确列出所有带桌面图标的用户可见应用（自动涵盖 Chrome、微信、计算器、备忘录、B站等，同时天然过滤掉绝大部分无界面的系统后台服务）。
  - **额外注意**：`<queries>` 中每个 `<intent>` 只能有一个 `<action>`，若需动态解析默认桌面（`CATEGORY_HOME`）、默认电话或输入法，需单独声明对应的 `<intent>` 块。
- **`QUERY_ALL_PACKAGES` 权限 `[已证实 — 强烈建议避免]`**：
  - Google Play 将 `QUERY_ALL_PACKAGES` 列为高危受限权限（[QUERY_ALL_PACKAGES Policy](https://support.google.com/googleplay/android-developer/answer/10158779?hl=en)），明确规定“只要能用更窄的 `<queries>` 方案完成，就不允许申请 `QUERY_ALL_PACKAGES`”。
  - **结论**：使用 `<queries>`（`MAIN`/`LAUNCHER`）完全满足白名单选择需求且上架零政策风险；过滤掉 `context.packageName` 自身即可。部分厂商 ROM 的双开/分身应用及预装占位图标的表现 `[尚待真机验证]`。

### 4.2 前台应用检测机制对比

| 维度 | `AccessibilityService`（事件驱动） | `UsageStatsManager.queryEvents()`（轮询） | 结论与依据 |
| :--- | :--- | :--- | :--- |
| **核心 API** | `TYPE_WINDOW_STATE_CHANGED` + `event.packageName` + `getWindows()` | `queryEvents()` 读取 `ACTIVITY_RESUMED` / `ACTIVITY_PAUSED`（`MOVE_TO_FOREGROUND` 自 API 29 已废弃） | [AccessibilityService](https://developer.android.com/guide/topics/ui/accessibility/views/service) / [UsageEvents.Event](https://developer.android.com/reference/android/app/usage/UsageEvents.Event) `[已证实]` |
| **所需权限** | `BIND_ACCESSIBILITY_SERVICE`（用户在无障碍设置手动开启） | `PACKAGE_USAGE_STATS`（用户在“使用情况访问权限”手动开启，通过 `AppOpsManager` 检测） | 两者均为特殊系统权限，无法运行时一键弹窗授权 `[已证实]` |
| **检测延迟** | **< 100ms（近乎实时）**，窗口切换瞬间由系统推送 | 取决于轮询间隔（通常 300ms–1000ms），用户能明显看到娱乐软件闪屏 | 无障碍延迟体验远优于轮询 `[已证实]` |
| **电量/CPU 开销** | **低**（严格只订阅 `TYPE_WINDOW_STATE_CHANGED`，切勿开启 `TYPE_WINDOW_CONTENT_CHANGED`） | **较高**（持续高频轮询唤醒 CPU） | 无障碍事件驱动更省电 `[已证实]` |
| **已知坑点** | 会频繁收到 `SystemUI`（音量条、通知栏）、输入法、Toast、系统弹窗事件，必须做白名单豁免与防抖 | 息屏/快速切换时偶发事件丢失或乱序；Chrome Custom Tabs/TWA 会归因到浏览器包名；仅保留约 7–8 天事件 | 无障碍需做严格的包名与窗口过滤 `[已证实]` |

### 4.3 应用限制机制对比：明确区分“检测”、“提示”与“真正系统级拦截”

| 方案 | 所属层级 | 工作原理与系统约束 | 普通消费级 Android 可行性 |
| :--- | :--- | :--- | :--- |
| **方案 A：`AccessibilityService` + `GLOBAL_ACTION_HOME` + 拦截提示页/无障碍悬浮窗** | **UI 级拦截（检测+强制退回+提示）** | 监测到非白名单窗口出现 → 立即执行 `performGlobalAction(GLOBAL_ACTION_HOME)` 将其压回后台，同时拉起本 App 的简洁拦截提示 `Activity`（或绘制 `TYPE_ACCESSIBILITY_OVERLAY`，后者甚至无需额外申请 `SYSTEM_ALERT_WINDOW`）。**本质是应用启动后毫秒级驱离，并非内核级阻止进程创建**。 | **`[已证实 — 最佳推荐]`** 普通非 Root 手机完全可行，延迟最低、最稳定。 |
| **方案 B：`UsageStatsManager` 轮询 + `SYSTEM_ALERT_WINDOW`（`TYPE_APPLICATION_OVERLAY`）** | **UI 级遮挡提示** | 轮询发现非白名单包名后，在顶层叠加全屏悬浮窗遮挡画面。注意 **Android 10+（API 29+）后台启动 Activity（BAL）限制** 与 **Android 15（API 35+）收紧**：未持有可见悬浮窗时无法从后台拉起 Activity（[Activity Security BAL](https://developer.android.com/guide/components/activities/secure-bal)）；且 Android 14 起非闹钟/通话类应用默认被回收 `USE_FULL_SCREEN_INTENT`。 | **`[已证实 — 仅作降级备选]`** 闪烁明显、耗电更高、Android 14–16 限制越来越严。 |
| **方案 C：`DevicePolicyManager`（`setPackagesSuspended` / Device Owner / Lock Task Mode）** | **真正 OS 级禁止启动** | `setPackagesSuspended()` 直接在系统层将应用图标置灰并彻底阻断启动；Lock Task Mode 将设备锁定到指定白名单应用。**但两者均硬性要求 App 成为 Device Owner（DO）或 Profile Owner（PO）**，必须通过恢复出厂设置企业配网或电脑 ADB 执行 `dpm set-device-owner`（[DevicePolicyManager](https://developer.android.com/reference/kotlin/android/app/admin/DevicePolicyManager.html)）。普通 `DeviceAdminReceiver` 无此权限。 | **`[普通 Android 不可行]`** 绝不能作为面向普通大众消费者的默认方案。 |

#### 必须正视的两个系统与商店政策红线
1. **Google Play 无障碍 API 政策 `[已证实]`**：
   - 专注/应用锁 App **严禁**设置 `isAccessibilityTool="true"`（该标记仅限残障辅助工具）。
   - 但 Google Play **允许**非辅助工具类 App 使用 `AccessibilityService` 执行“静态、用户明确定义的确定性规则自动化”（如“打开非白名单应用 → 退回主页”），前提是：在 App 内提供独立、醒目的**显著披露弹窗（Prominent Disclosure）**，明确声明仅在本地读取当前窗口包名、不采集屏幕内容/不上传数据，且在 Play Console 提交完整演示视频通过审核（[Use of the AccessibilityService API](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en)）。
2. **Android 13–15+ 受限设置（Restricted Settings）`[已证实]`**：
   - 通过浏览器下载 APK **侧载安装（Sideload）**时，Android 13+ 会默认置灰该 App 的无障碍开关，用户必须先进入 `应用信息 → 右上角菜单 → 允许受限设置` 后才能开启（[Restricted settings](https://support.google.com/android/answer/12623953?hl=en)）。通过 Google Play 或正规商店安装则无此阻碍。若前期直接发 APK 内测，必须在权限引导页内置图文教程。

### 4.4 后台倒计时、前台服务与进程/重启恢复

1. **单调时钟防篡改 `[已证实]`**：
   - **必须使用 `SystemClock.elapsedRealtime()`**：它是单调递增时钟且**包含深度休眠（Deep Sleep）时间**，完全不受用户手动修改系统时间或切换时区影响（[SystemClock](https://developer.android.com/reference/android/os/SystemClock)）。
   - **严禁使用 `SystemClock.uptimeMillis()`**（息屏深度休眠时会停止计时）或单独依赖 `System.currentTimeMillis()`（用户把手机时间往后调 1 小时即可秒破倒计时）。
   - **跨重启恢复公式**：`elapsedRealtime()` 在手机重启后会归零，因此每次状态变更（开始/暂停/继续）需通过 **Jetpack DataStore** 原子持久化：`state`、`totalDurationMs`、`remainingAtAnchorMs`、`anchorElapsedMs`、`anchorWallClockMs`、`bootCount`（`Settings.Global.BOOT_COUNT`）与 `sessionId`。
     - **同一次开机内**（`currentBootCount == bootCount`）：`remainingMs = max(0, remainingAtAnchorMs - (elapsedRealtime() - anchorElapsedMs))` —— 100% 免疫改时间、息屏与进程被杀。
     - **检测到设备重启后**（`currentBootCount != bootCount` 或 `elapsedRealtime() < anchorElapsedMs`）：在 `BOOT_COMPLETED` 中降级用墙钟差值计算 `elapsedAcrossReboot = max(0, currentTimeMillis() - anchorWallClockMs)`（钳位 $\ge 0$ 防止回调时间增加时长），重新锚定新的 `anchorElapsedMs` 与 `bootCount`。
2. **Android 14/15 前台服务（FGS）类型与 `BOOT_COMPLETED` 限制 `[已证实]`**：
   - Android 14（API 34+）强制每个前台服务声明 `foregroundServiceType`。
   - `shortService` 上限约 **3 分钟**，`dataSync` 在 Android 15（API 35）有 **24 小时内累计 6 小时配额**且政策不符；**唯一合适的是 `specialUse`**（需声明 `FOREGROUND_SERVICE_SPECIAL_USE` 及 `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" .../>`，并在 Play Console 报备用途）（[FGS service types](https://developer.android.com/develop/background-work/services/fgs/service-types)）。
   - **重启恢复避坑**：Android 15 禁止从 `BOOT_COMPLETED` 直接启动多种 FGS（[Android 15 FGS changes](https://developer.android.com/about/versions/15/changes/foreground-service-types)）。最佳实践是：`BOOT_COMPLETED` 接收器**不启动 FGS**，而是直接读取 DataStore 重算剩余时间 → 用 `AlarmManager` 补种结束闹钟 → 用 `NotificationManagerCompat` 直接恢复倒计时通知；而 `AccessibilityService` 会由系统自动重新绑定接管拦截。
3. **精准结束闹钟与通知栏原生倒计时 `[已证实]`**：
   - **闹钟**：使用 `AlarmManager.setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP, ...)` 保证 Doze 深度休眠下准时触发专注结束。权限推荐声明 **`SCHEDULE_EXACT_ALARM`**（Android 14+ 新装默认关闭，需用 `canScheduleExactAlarms()` 检查并引导开启，拒绝时优雅降级为 `setAndAllowWhileIdle()` + 前台服务协程），**不要盲目声明 `USE_EXACT_ALARM`**（Google Play 仅限纯闹钟/日历类 App，跨界应用锁极易被拒）（[Schedule exact alarms](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms)）。
   - **通知栏零耗电倒计时**：使用 `NotificationCompat.Builder.setUsesChronometer(true).setChronometerCountDown(true).setWhen(System.currentTimeMillis() + remainingMs)`，由 SystemUI 进程原生渲染跳秒，**彻底杜绝每秒刷新通知的 IPC 耗电与限流**。当收到 `ACTION_TIME_CHANGED` 时仅重算通知的 `setWhen`，不动单调时钟锚点。Android 14+ 允许用户滑掉常驻通知，滑掉不会杀掉 FGS，切勿死循环强弹通知。
4. **厂商后台保活与电池优化政策 `[已证实 / 尚待真机验证]`**：
   - 小米 HyperOS、华为/荣耀 MagicOS、OPPO ColorOS、vivo OriginOS、三星 OneUI 均存在超纲查杀后台的机制（[dontkillmyapp.com](https://dontkillmyapp.com/)）。
   - **Play 政策红线**：不要声明 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 弹窗直请权限（非即时通讯类极易被 Play 拒审），而是用免权限的 `Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` 跳转系统列表 + 1 页精简的国产机型“允许自启动/后台无限制”图示引导。

### 4.5 防绕过能力边界（诚实划清红线）
| 绕过手段 | 普通非 Root Android 能否阻止 | 工程与合规处理建议 |
| :--- | :--- | :--- |
| 在系统设置中强制停止 / 清除数据 / 卸载 | **`[普通 Android 不可行]`** | 承认系统底线，不强迫用户装 ADB/Device Owner |
| 手动关闭无障碍服务或悬浮窗权限 | **`[普通 Android 不可行]`** | 在 App 首页与专注页实时检测权限状态，发现被关闭时立即提示“保护已中断”并一键引导恢复 |
| 重启进入安全模式（Safe Mode）或 Android 15 私人空间 | **`[普通 Android 不可行]`** | 超出普通 App 权限边界，不试图对抗 OS 安全机制 |
| 专注期间习惯性打开娱乐应用（无意识冲动） | **`[已证实 — 核心可解决]`** | 毫秒级退回桌面并弹出极简提示，彻底打断肌肉记忆 |
| 专注期间一时冲动点“提前结束” | **`[已证实 — 温和摩擦可解决]`** | 增加 10–15 秒长按/冷静倒计时确认，而非死锁手机 |

> **合规红线**：严禁利用无障碍服务自动点击系统设置中的“取消”按钮、隐藏桌面图标或死锁“设置/卸载”界面，这既违反 Google Play 恶意软件政策，也会导致用户手机卡死时无法自救。

---

## 5. 白名单机制的最佳实现方案

### 5.1 三层包名放行架构（最简单且最安全）
在 `AccessibilityService` 收到前台窗口切换事件 `pkg` 时，采用 **O(1) HashSet 判定**，按以下三层逻辑放行：

1. **第一层：本应用自身（永远放行）**
   - `context.packageName`（确保用户随时能回来看倒计时、暂停或结束）。
2. **第二层：系统安全隐式豁免集（启动时动态解析 + 静态兜底，用户不可关闭）** `[已证实]`
   - **默认桌面 Launcher**：动态查询 `Intent(ACTION_MAIN).addCategory(CATEGORY_HOME)` 对应的包名（让用户能回到桌面去点白名单应用）。
   - **电话与紧急呼叫**：动态查询 `TelecomManager.getDefaultDialerPackage()`，并放行系统通话界面与紧急呼叫包名（如 `com.android.incallui`、`com.android.server.telecom`、`com.android.emergency`）。
   - **输入法（IME）**：动态读取 `InputMethodManager.getEnabledInputMethodList()` 中的全部包名（确保在词典、笔记里能正常打字）。
   - **系统核心 UI 与权限框**：`com.android.systemui`（锁屏、下拉通知栏、音量条、快捷开关）、`com.google.android.permissioncontroller`、`com.android.permissioncontroller`（系统权限授权弹窗）。
   - **系统设置（`com.android.settings`）策略**：MVP 默认**放行系统设置**（避免用户无法连 Wi-Fi、连蓝牙耳机或排查异常，也不触碰恶意锁死红线）；V1.1 可作为可选“进阶防绕过”开关，并必须留有倒计时应急出口。
3. **第三层：用户主动勾选的“允许使用的应用”白名单（持久记忆上次选择）**
   - 例如：微信、欧路词典、AnkiDroid、WPS/PDF 阅读器、计算器、网易云音乐。

### 5.2 多应用切换与多窗口/小窗处理
- **白名单内自由切换**：用户从专注页回桌面 → 打开 PDF 阅读器 → 切到欧路词典查词 → 下拉通知栏看剩余时间，全程**零弹窗、零悬浮窗遮挡**。
- **非白名单拦截与防抖**：
  - 仅在 `event.eventType == TYPE_WINDOW_STATE_CHANGED` 且 `pkg` 不在三层放行集内时触发。
  - 过滤纯系统无焦点浮层（如 Toast、音量条），并对同一包名做 **500ms 节流（Debounce）**，防止连续触发导致闪烁。
  - 触发动作：立即调用 `performGlobalAction(GLOBAL_ACTION_HOME)` + 启动本 App 单例拦截提示 `Activity`（`FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_CLEAR_TOP`），或优先显示无障碍悬浮窗 `TYPE_ACCESSIBILITY_OVERLAY`（无需额外悬浮窗权限，且绕开 Android 15 后台拉起 Activity 的 BAL 限制）。
- **分屏、画中画（PiP）与厂商小窗模式** `[尚待真机验证]`：
  - 单纯监听 `TYPE_WINDOW_STATE_CHANGED` 可能漏掉“一边开白名单笔记、一边小窗挂抖音”的场景。
  - **推荐方案**：在无障碍配置中启用 `FLAG_RETRIEVE_INTERACTIVE_WINDOWS`，窗口变更时遍历 `service.windows`（`AccessibilityWindowInfo`），若发现任意 `TYPE_APPLICATION` 类型的可见窗口所属包名不在白名单内，即触发拦截。不同国产 ROM 小窗模式是否响应 `GLOBAL_ACTION_HOME` 必须在 Phase 0 真机实测。

---

## 6. 最终推荐的产品交互流程

### 6.1 页面精简结论：3 个主页面 + 1 个底部弹层（极致收敛）
完全不需要复杂的“Tab 栏 + 侧边栏 + 多级设置页”。整个 App 收敛为 **3 个全屏页面 + 1 个首页直出的应用选择半屏/全屏页**：

1. **首页（准备专注页 — 唯一入口）**
   - **顶部**：极简标题 + 权限健康指示点（绿色=就绪；黄色/红色=缺失无障碍或通知权限，点击直达极简授权引导）+ 轻量历史记录图标。
   - **中部（核心 1 — 时间设置）**：大号当前时长显示（默认记忆上次时长，首次默认 **45 分钟**）+ 4 个快捷胶囊（`25分` / `45分` / `60分` / `自定义`）。
   - **中下部（核心 2 — 允许使用的应用）**：一行清晰的卡片，直接横向展示当前已选应用图标（如 `[词典] [PDF] [计算器]` + `+ 选择应用`），下方附一行灰色小字提示“其余普通应用将在专注期间受限，电话与系统基础功能不受影响”。点击卡片直接唤起**应用选择页**。
   - **底部（核心 3 — 开始按钮）**：醒目的单一大按钮 **`开始专注`**。
2. **应用选择页（单页聚焦，无二级目录）**
   - 顶部固定搜索框（实时按应用名过滤）。
   - 快捷操作条：显示“已选 N 个” + `一键清空` + （可选）1–2 个轻量建议标签如“仅当前已选”。
   - 列表区：**已选应用自动置顶**，其余按字母/常用排序，每行仅展示“应用图标 + 应用名称 + 勾选框”。
   - 底部固定 `完成` 按钮，返回首页并立即持久化白名单。
3. **专注页面（沉浸倒计时页）**
   - **主视觉**：超大等宽字体剩余时间（如 `59:42`）+ 平滑动态进度环 + 状态标签（`专注中 · 预计 21:05 结束`）。
   - **次视觉**：一行可点击的小胶囊展示“本次允许的 N 个应用”（点击可查看列表，并内嵌“需要临时加 1 个应用？”的 15 秒冷静救援入口）。
   - **底部操作**：`暂停 / 继续` + `提前结束`（长按 3 秒或 10 秒冷静确认防误触）。
   - **切出行为**：切到白名单应用时，主界面自然退到后台，**绝不弹出遮挡层**；用户可通过通知栏实时倒计时或桌面图标随时返回专注页。
4. **拦截提示层（触发非白名单应用时）**
   - 极简克制卡片：应用名称提示（“正在专注中，暂不可使用抖音”）+ 当前剩余时间（`还剩 42 分 18 秒`）+ 主按钮 **`返回专注`**。
5. **专注结束页（完成反馈）**
   - 简洁的完成图标 + 本次专注时长（如 `已完成 60 分钟专注`）+ “所有应用已自动恢复正常使用” + 主按钮 **`返回首页`**（本地自动写入轻量记录）。

### 6.2 完整用户流程与状态机（含 60 分钟典型场景）

```mermaid
flowchart TD
    A["打开 App（首页）"] --> B{"核心权限是否就绪？<br/>（无障碍 + 通知）"}
    B -- "未就绪" --> C["极简权限引导页<br/>（显著披露 + 跳转开启）"]
    C --> A
    B -- "已就绪" --> D["设置时长（如 60 分钟）<br/>+ 点击允许应用卡片"]
    D --> E["应用选择页<br/>（搜索/多选学习应用 → 完成）"]
    E --> F["点击「开始专注」"]
    F --> G["进入 RUNNING 状态<br/>启动前台服务 + 精准闹钟 + 通知栏倒计时"]
    G --> H["专注倒计时页"]
    H --> I["用户返回桌面/切换应用"]
    I --> J{"AccessibilityService<br/>检测前台包名"}
    J -- "在白名单或系统豁免集" --> K["正常使用学习应用<br/>（无遮挡，通知栏可见倒计时）"]
    K --> I
    J -- "非白名单应用" --> L["执行 GLOBAL_ACTION_HOME<br/>+ 弹出极简拦截提示（显示剩余时间）"]
    L --> H
    H --> M{"用户操作或定时触发"}
    M -- "点击暂停" --> N["PAUSED 状态<br/>冻结剩余时长、取消闹钟、暂停拦截"]
    N -- "点击继续" --> G
    M -- "长按/冷静确认提前结束" --> O["IDLE 状态<br/>解除拦截、停止服务、返回首页"]
    M -- "单调时钟归零 / Alarm 触发" --> P["COMPLETED 状态<br/>自动解除限制 + 保存记录 + 结束提醒"]
    P --> Q["专注结束页 → 返回首页"]
```

### 6.3 异常状态处理机制
- **权限在专注中途被用户手动关闭**：`AccessibilityService.onUnbind()` 触发或首页/专注页 `onResume` 轮询检测到服务失效 → 专注页顶部出现醒目横幅“应用限制已暂停（无障碍服务已关闭）”，但倒计时不崩溃，点击横幅可一键恢复。
- **App 进程被后台清理**：用户再次打开 App、或 `AlarmManager` 到点、或系统重新拉起 `AccessibilityService` 时，直接读取 DataStore 中的 `anchorElapsedMs` 无缝还原精准剩余时间与拦截状态。
- **手机重启**：`BOOT_COMPLETED` 自动用墙钟差值重算剩余时间，若已超时则直接结单并发送完成通知；若未超时则补种结束闹钟并恢复倒计时通知。

---

## 7. Android 技术栈与整体架构

### 7.1 技术栈对比与明确选型

| 选型维度 | **Kotlin + Jetpack Compose（Material 3）** | Kotlin + XML Views | Java + Android 原生 | Flutter |
| :--- | :--- | :--- | :--- | :--- |
| **自定义进度环与极简动效** | **极佳**：`Canvas` + `drawArc` + `StateFlow` 声明式驱动，代码极精炼 | 良好：需自定义 `View.onDraw` + `ValueAnimator`，样板代码多 | 一般：样板代码冗长 | 极佳：`CustomPainter` 流畅 |
| **系统底层能力集成** | **原生零损耗**：直接对接 `AccessibilityService`、`AlarmManager`、FGS、协程 | 原生零损耗 | 原生，但缺少协程与 Flow 优势 | **摩擦极高**：无障碍、FGS、开机广播全都要手写 Kotlin Platform Channel |
| **悬浮窗拦截界面** | **注意坑点**：`ComposeView` 放进 `WindowManager` 需手写 `LifecycleOwner`/`SavedStateRegistryOwner`；**推荐局部用轻量 XML View** | 最简单：直接 inflate XML 挂载 | 简单但繁琐 | **不适用**：悬浮窗内起 Flutter Engine 内存与启动开销过大 |
| **包体积与冷启动** | 较小（R8 压缩后通常约 5–12 MB），配合 Baseline Profiles 冷启动快 | 最小、最快 | 最小、最快 | 较大（内嵌引擎），中低端机冷启动偏慢 |
| **2026 生态与 AI 协同开发（Antigravity）** | **最佳**：Google 官方主推，单文件 UI+状态语义清晰，AI 生成与重构准确率最高 | 维护模式，跨 XML/Kotlin 上下文分散 | 过时，新 Jetpack 库均为 Kotlin-first | 仅适合跨 iOS+Android，纯 Android 系统工具属于过度设计 |

**最终推荐技术栈（务实原生方案）**：
- **核心语言与 UI**：**Kotlin + Jetpack Compose（Material 3）**（`minSdk = 26` 或 `30`，`targetSdk = 35/36`）。
- **拦截提示层**：优先使用**单例透明/全屏 Compose `Activity`** 配合 `GLOBAL_ACTION_HOME`；若使用 `TYPE_ACCESSIBILITY_OVERLAY` 悬浮窗，则该浮层采用**单个极简 XML Layout**，彻底规避 `ComposeView` 在 `WindowManager` 中的生命周期坑点 `[已证实]`。
- **状态与数据**：**Jetpack DataStore（Preferences）** 存当前专注状态机与白名单包名集合（防并发崩溃）；**Room（SQLite）** 存极简专注历史记录。
- **架构模式**：单 Activity + MVVM / UDF（单向数据流）+ Kotlin Coroutines / `StateFlow` + Hilt（或轻量手动依赖注入 Container，极简 App 手动 DI 反而减少编译开销）。

### 7.2 整体 8 大模块职责与核心 API 映射

| 模块名称 | 核心职责 | 依赖关系 | 关键 Android API |
| :--- | :--- | :--- | :--- |
| **1. 首页与交互模块 (`ui.home` / `ui.focus` / `ui.complete`)** | 时长选择、已选白名单预览、大号倒计时环、暂停/继续/结束、完成反馈 | 观察 `FocusSessionManager` 的 `StateFlow` | Compose Material 3、`Canvas.drawArc` |
| **2. 应用选择模块 (`ui.apppicker` + `data.InstalledAppsRepository`)** | 异步加载可启动应用列表（图标/名称/包名）、搜索过滤、多选与一键清空 | 独立读取 `PackageManager`，写入 `WhitelistRepository` | `PackageManager.queryIntentActivities`、`<queries>`（`MAIN`/`LAUNCHER`） |
| **3. 白名单管理模块 (`domain.WhitelistPolicy`)** | 维护用户白名单 + 动态组装系统安全豁免集，提供 O(1) `isAllowed(pkg)` 判定 | 被 `AppBlockerService` 与 `HomeViewModel` 调用 | `TelecomManager`、`InputMethodManager`、`CATEGORY_HOME` 解析 |
| **4. 专注计时模块 (`domain.FocusTimerEngine` + `service.FocusForegroundService`)** | 单调时钟计算、FGS 生命周期、通知栏原生倒计时、结束精准闹钟 | 读写 `SessionPersistence`，状态变化广播通知拦截模块 | `SystemClock.elapsedRealtime()`、`AlarmManager.setExactAndAllowWhileIdle()`、`NotificationCompat.setChronometerCountDown(true)`、`specialUse` FGS |
| **5. 应用检测模块 (`service.FocusAccessibilityService`)** | 监听前台窗口切换与多窗口状态，过滤噪声事件并做 500ms 防抖 | 查询 `WhitelistPolicy` 与当前 `SessionState` | `AccessibilityService`、`TYPE_WINDOW_STATE_CHANGED`、`FLAG_RETRIEVE_INTERACTIVE_WINDOWS`、`getWindows()` |
| **6. 应用限制模块 (`blocker.AppInterceptionController`)** | 执行非白名单驱离并展示极简拦截提示（剩余时间 + 返回专注） | 被 `FocusAccessibilityService` 触发 | `performGlobalAction(GLOBAL_ACTION_HOME)`、`TYPE_ACCESSIBILITY_OVERLAY`（或拦截 `Activity`） |
| **7. 状态持久化模块 (`data.SessionStore` + `data.HistoryDao`)** | 原子持久化计时锚点、白名单、`bootCount` 与完成记录，支持进程被杀/重启恢复 | 被计时模块、开机广播接收器与无障碍服务共享 | Jetpack DataStore、Room、`BOOT_COMPLETED`、`ACTION_TIME_CHANGED` |
| **8. 权限与保活引导模块 (`permissions.PermissionHealthChecker`)** | 检测无障碍、通知、精准闹钟与电池优化状态，提供免越界的一键跳转与国产机型图文向导 | 被首页顶部状态栏与“开始专注”前校验调用 | `Settings.ACTION_ACCESSIBILITY_SETTINGS`、`canScheduleExactAlarms()`、`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` |

---

## 8. 核心技术风险与解决方案

| 风险等级 | 风险描述 | 触发场景 / 原因 | 务实解决方案 | 状态 |
| :--- | :--- | :--- | :--- | :--- |
| **P0 极高** | **国产 ROM 后台杀进程 / 自动关闭无障碍** | 小米 HyperOS、OPPO ColorOS、vivo OriginOS、华为/荣耀、三星深睡眠策略 | 1）严格使用单调时钟+DataStore 保证即使被杀也不丢计时；2）内置免权限跳转 `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` + 1 页厂商自启动指引；3）权限掉线时 UI 诚实告警 | `[尚待真机验证]` |
| **P0 极高** | **Android 13–15 侧载 APK 触发“受限设置”** | 直接发 APK 测试或非应用商店渠道安装时，无障碍开关灰显不可点 | 权限引导页检测 Android 13+ 并内置 3 步“允许受限设置”图文指引；正式发布优先走 Google Play / 正规应用商店 | `[已证实]` |
| **P0 极高** | **Google Play 审核拒审（无障碍 / FGS / 精准闹钟）** | 误设 `isAccessibilityTool=true`、缺显著披露弹窗、滥用 `QUERY_ALL_PACKAGES` 或 `USE_EXACT_ALARM` | 坚决不用 `QUERY_ALL_PACKAGES` 和 `USE_EXACT_ALARM`；无障碍配独立显著披露弹窗与演示视频；FGS 用 `specialUse` 并规范填写 `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` | `[已证实]` |
| **P1 高** | **Android 15 后台拉起 Activity（BAL）拦截** | 从 `AccessibilityService` 直接 `startActivity` 弹出拦截页在部分新系统/ROM 上被静默阻断 | 优先使用 `GLOBAL_ACTION_HOME` + `TYPE_ACCESSIBILITY_OVERLAY` 轻量 XML 拦截层（完全不触发 BAL 限制，也无需 `SYSTEM_ALERT_WINDOW`） | `[已证实]` |
| **P1 高** | **分屏 / 画中画 / 厂商小窗逃逸** | 用户开白名单笔记的同时，侧边栏拉出抖音小窗 | 启用 `FLAG_RETRIEVE_INTERACTIVE_WINDOWS` 扫描全部可见窗口，并在真机验证小窗驱离效果 | `[尚待真机验证]` |
| **P2 中** | **用户漏选词典/计算器导致挫败弃用** | 纯白名单下中途急需某个未勾选的学习工具 | 专注页提供带 **15 秒冷静等待**的“本次临时允许 1 个应用”救援通道 | `[已证实]` |
| **P2 中** | **Android 17 高级保护模式吊销无障碍** | 开启系统最高级安全防护的极少数设备（Freedom 2026 文档已实证） | 权限检测器明确识别并给出清晰说明，不做无效循环跳转 | `[已证实]` |

---

## 9. MVP 第一版功能清单（严控范围）

### 必做功能（P0 — 缺一不可）
1. **极简首页**：常用时长快捷选（25/45/60/90 分）+ 自定义分钟输入 + 记忆上次时长 + 允许应用卡片预览 + 开始专注按钮。
2. **单一白名单选择器**：读取所有可启动应用（图标+名称）、搜索、多选、已选置顶、一键清空、持久化记忆上次选择。
3. **系统安全隐式豁免层**：自动动态豁免本 App、默认桌面、电话/紧急呼叫、输入法、SystemUI、权限弹窗。
4. **核心专注引擎**：单调时钟倒计时、`specialUse` 前台服务、通知栏原生 Chronometer 倒计时、`AlarmManager` 精准结束触发。
5. **无障碍实时拦截**：`AccessibilityService` 检测非白名单应用 → 退回桌面 + 展示极简拦截提示（剩余时间 + 返回专注）。
6. **专注中控制与防误锁**：大号倒计时环、暂停/继续、防误触提前结束（长按或 10 秒确认）、15 秒冷静期“临时添加 1 个应用”。
7. **状态恢复与结束闭环**：进程被杀恢复、重启恢复、改系统时间不漂移、到点自动解除限制、完成反馈页 + 本地 Room 轻量记录列表。
8. **权限健康体检与引导**：无障碍显著披露弹窗、通知权限、精准闹钟权限、电池优化设置跳转。

### 明确不做（V1 严禁加入）
- 任何形式的第二套黑名单 / 网址拦截 / 关键词拦截 / 短视频局部拦截。
- 账号系统、云同步、多端同步、自习室、排行榜、好友组队、分享海报。
- 种树/养成游戏化、白噪音/番茄音乐、复杂数据图表与周报月报。
- 待办事项（ToDo）管理、课程表、学习计划、习惯打卡。
- 激进防卸载 / Device Owner / 强制锁死系统设置。

### V1.1 可按需迭代（MVP 验证稳定后再看）
- 桌面一键启动小组件（Widget）或快捷开关瓷贴（Quick Settings Tile）。
- 1–2 个轻量白名单场景预设（如“纯离线自习：0 应用”、“查词阅读”）。
- Android 16+ Live Updates 锁屏/状态栏实时胶囊适配。

---

## 10. 正式开发前的技术验证计划（Phase 0 PoC）

在投入任何精致 UI 开发前，先用 3–5 天在 **2–3 台真实 Android 手机**（至少包含 1 台 Pixel/类原生 Android 14–16 + 1 台国产主流 ROM 如 HyperOS/ColorOS/OriginOS）完成以下 **9 项最小实验**。**每一项全部通过后再进入正式开发。**

| 编号 | 验证目标 | 最小实现思路 | 测试方法 | 预期结果 | 失败后的替代方案 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **V1** | **获取并展示可选择的应用列表** | Manifest 加 `<queries>`（`MAIN`/`LAUNCHER`），调用 `queryIntentActivities()` 读取名称与图标 | 在 Android 11–16 真机与国产机对比桌面图标，检查微信、计算器、PDF、浏览器是否齐全且无大量无界面系统包 | 用户可见学习/娱乐应用 100% 出现，无杂乱系统服务，加载耗时 < 500ms | 若特定 OEM 系统工具未带 `LAUNCHER` 需豁免，加入静态包名白名单补全 |
| **V2** | **准确识别当前前台应用** | 注册极简 `AccessibilityService`，仅订阅 `TYPE_WINDOW_STATE_CHANGED`，打 Logcat 记录 `event.packageName` | 连续快速切换桌面、微信、浏览器、音量条、输入法、下拉通知栏、权限弹窗 | 切应用时 < 100ms 输出准确包名；SystemUI/输入法事件可被清晰识别与过滤 | 若某 ROM 对特定弹窗漏报包名，结合 `rootInActiveWindow?.packageName` 二次校验 |
| **V3** | **白名单与系统豁免判定** | 用 `HashSet` 组合用户勾选包名 + 动态解析的默认桌面/电话/IME + `systemui` | 专注开启后测试：接听来电、在笔记软件呼出输入法打字、调音量、下拉通知栏、回桌面 | 上述系统必要操作 100% 流畅无误拦，白名单应用自由切换 | 若某国产机通话/权限控制器包名非标准，实测抓取包名并加入 OEM 兼容映射表 |
| **V4** | **进入非白名单应用时及时拦截** | 检测到非白名单包名 → `performGlobalAction(GLOBAL_ACTION_HOME)` + 显示 `TYPE_ACCESSIBILITY_OVERLAY` 提示层（500ms 防抖） | 从桌面、多任务最近列表、通知栏点击非白名单应用（如抖音/B站）；同时测试**分屏与小窗模式** | 普通全屏打开在 < 200ms 内退回桌面并弹出提示，无闪烁死循环；分屏/小窗通过 `getWindows()` 识别 | 若 `TYPE_ACCESSIBILITY_OVERLAY` 在某机型受限，降级为 `GLOBAL_ACTION_HOME` + 单例拦截 `Activity`（需校验 BAL 表现） |
| **V5** | **白名单应用正常切换与运行** | 勾选 3 个常用学习软件，专注中在三者间及主 App 间来回切换 10 分钟 | 观察是否误触拦截、是否出现悬浮窗遮挡阅读/输入、能否从通知栏一键回专注页 | 全程零误拦、零界面遮挡、切换流畅 | 优化 `TYPE_WINDOW_STATE_CHANGED` 防抖窗口与瞬态过渡页忽略逻辑 |
| **V6** | **后台维持准确倒计时** | 用 `elapsedRealtime()` + `specialUse` FGS + `AlarmManager.setExactAndAllowWhileIdle()` + 原生 Chronometer 通知 | 开启 30 分钟倒计时 → 息屏静置 + 用 `adb shell dumpsys deviceidle force-idle` 强进 Doze → 中途手动把系统时间往后调 2 小时 | 改系统时间后剩余时间不变（通知栏自动重对齐）；Doze 状态下到点误差 ≤ 5 秒自动触发结束 | 若用户拒绝精准闹钟权限，降级为 `setAndAllowWhileIdle()` + FGS 协程兜底，误差提示在引导页说明 |
| **V7** | **进程被回收与重启后恢复状态** | 状态写入 DataStore（含 `bootCount` 与双锚点），注册 `BOOT_COMPLETED` | 专注运行 2 分钟后：① `adb shell am kill <pkg>` 模拟系统回收；② 重启手机 | ① 再次打开或闹钟响起时剩余时间误差 < 1 秒；② 重启后自动重算剩余时间并恢复通知与结束闹钟 | 若某国产 ROM 拦截 `BOOT_COMPLETED`，在用户下次解锁/打开 App 或系统重绑无障碍时执行懒恢复 |
| **V8** | **权限被关闭后的异常识别与处理** | 在 `onUnbind()` 与 `onResume()` 检测 `AccessibilityManager` 启用列表 | 专注进行中，手动去系统设置关闭无障碍权限，再切回 App | App 1 秒内无崩溃地展示“保护已中断”状态条，并提供一键跳转恢复 | 增加定时轻检查（仅在专注页可见时）确保 UI 状态与系统同步 |
| **V9** | **专注结束后可靠解除限制** | 闹钟/倒计时归零触发状态转为 `IDLE/COMPLETED`，清空内存拦截标记，移除浮层并 `stopForeground()` | 分别测试：① 自然倒计时结束；② 息屏状态下自然结束；③ 提前结束；④ 结束后立刻打开此前被拦的应用 | 4 种场景均在 1 秒内彻底解除拦截，通知栏消失，历史记录不重复写入（`sessionId` 幂等） | 在无障碍服务拦截入口增加硬校验：`if (elapsedRealtime() >= endElapsedMs) { autoComplete(); return }` 防止闹钟延迟导致超时死锁 |

---

## 11. 分阶段开发路线（可直接移交 Antigravity 拆解执行）

### Phase 0：技术验证 PoC（第 1 周，3–5 天）
- 建立空白 Kotlin 工程，不写精美 UI，仅用最简按钮跑通 **V1–V9 全部真机实验**。
- 输出实测记录表（覆盖 Pixel/类原生 + 至少 1 台国产主力机型），锁定最终拦截方案（`TYPE_ACCESSIBILITY_OVERLAY` vs 拦截 `Activity`）与 OEM 豁免包名表。

### Phase 1：核心骨架与单调计时闭环（第 2 周）
- 搭建 MVVM + DataStore + Room 基础架构。
- 完成 `FocusTimerEngine`、`FocusForegroundService`（`specialUse`）、`AlarmManager` 调度、原生 Chronometer 通知栏、`BOOT_COMPLETED` 与 `ACTION_TIME_CHANGED` 恢复逻辑。
- 完成单元测试：验证暂停/继续、改时间、跨重启与 `sessionId` 幂等结单数学逻辑。

### Phase 2：白名单选择器与无障碍拦截闭环（第 3 周）
- 完成 `InstalledAppsRepository`（异步缓存图标）与极简**应用选择页**（搜索、多选、已选置顶、清空）。
- 完成 `WhitelistPolicy`（三层放行）与 `FocusAccessibilityService` + 拦截提示层。
- 串联完整 4 个界面（首页、应用选择页、专注倒计时页、完成反馈页）与 15 秒“临时加 1 个应用”救援流程。

### Phase 3：权限体验、厂商适配与灰度打磨（第 4 周）
- 完成合规的**无障碍显著披露弹窗**、Android 13+ 受限设置图文引导、免权限电池优化跳转与国产机型保活指引页。
- 开展 7 天真实自用灰度测试（重点压测 60–120 分钟学习、息屏、来电、切换词典/PDF、小窗/分屏边界）。
- 优化冷启动、深色模式与 Material 3 动效细节，准备内测包或上架材料（Play 商店无障碍演示视频与 FGS 声明）。

---

## 12. 最终可行性结论与 7 项核心决策

### 1. 产品是否值得开发？
**值得开发（Go）。** 2026 年的 Android 专注工具市场存在明显的供给断层：系统自带 Digital Wellbeing 过于软弱且碎片化，头部竞品（Forest、Stay Focused、AppBlock、Opal、番茄ToDo）则普遍陷入功能臃肿或订阅制付费墙反噬。一款把“纯白名单 + 极简倒计时 + 可靠拦截”做到极致的原生工具，具有真实且清晰的差异化价值。

### 2. 白名单模式是否是最合理的应用管理方式？
**是的，对学习专注场景而言是最优解。** 它符合“只把必备文具放到书桌上”的第一性原理，选择成本比黑名单低一个量级且默认封闭防漏拦。唯一前提是必须配套**“系统安全隐式豁免层”**与**“15 秒冷静期临时加 1 个应用”**，彻底消除误锁恐慌。

### 3. 普通 Android 手机能否满足核心需求？
**能满足核心学习专注需求，但必须接受系统安全边界。** 在非 Root 消费级手机上，完全可以实现 < 200ms 的非白名单驱离拦截、精准不漂移的后台倒计时和进程恢复；但**无法**在操作系统底层像企业设备一样永久阻止用户卸载、强制停止或手动关掉无障碍权限。产品定位应是**“高可靠自律辅助工具”**，而非“防破解监牢”。

### 4. 最推荐的技术方案是什么？
- **技术栈**：**Kotlin + Jetpack Compose（Material 3）** + **Jetpack DataStore** + **Room**（若采用悬浮窗拦截层，该浮层单独用轻量 XML View）。
- **应用列表**：`<queries>`（`ACTION_MAIN` + `CATEGORY_LAUNCHER`）+ `PackageManager.queryIntentActivities()`（不用 `QUERY_ALL_PACKAGES`）。
- **检测与拦截**：`AccessibilityService`（仅订阅 `TYPE_WINDOW_STATE_CHANGED` + 启用 `FLAG_RETRIEVE_INTERACTIVE_WINDOWS`）+ `GLOBAL_ACTION_HOME` + `TYPE_ACCESSIBILITY_OVERLAY`（或单例拦截页）。
- **后台计时**：`SystemClock.elapsedRealtime()` 单调时钟锚点 + `specialUse` 前台服务 + 通知栏原生 Chronometer + `AlarmManager.setExactAndAllowWhileIdle()`（使用 `SCHEDULE_EXACT_ALARM` + 降级兜底）。

### 5. 第一版（MVP）究竟需要做哪些功能？
严格限定在 8 件事：**首页（时长+白名单预览+开始）、单页白名单选择器（搜索/多选/清空/记忆）、三层系统隐式豁免、单调时钟后台倒计时与通知栏、无障碍实时拦截提示、专注页（暂停/防误触结束/15秒临时加应用）、崩溃/重启恢复与自动解除、合规权限与厂商保活引导**。

### 6. 哪些功能不应该做？
**坚决不做**：第二套黑名单、网址/关键词/短视频局部拦截、待办/课程表/计划管理、账号与云同步、自习室/社交/排行榜、种树游戏化、白噪音商店、复杂统计报表、以及试图强制锁死系统设置或阻止卸载的违规对抗逻辑。

### 7. 开发前首先验证哪几个技术难点？
优先死磕 **4 个最高风险点**（对应 Phase 0 实验 V2、V4、V6、V7）：
1. **无障碍实时检测与拦截体验（V2 + V4）**：验证 `GLOBAL_ACTION_HOME` + `TYPE_ACCESSIBILITY_OVERLAY` 在真机上的响应速度、防抖稳定性，以及分屏/国产小窗的拦截表现。
2. **国产 ROM 后台存活与受限设置流程（V6 + 厂商实测）**：验证 HyperOS / ColorOS / OriginOS 在息屏 60 分钟后，无障碍服务与 `specialUse` 前台服务是否会被系统强杀。
3. **单调时钟 + 进程被杀 / 改时间 / 重启恢复（V6 + V7）**：实测 `adb am kill`、Doze 模式、手动调快时间与重启后的剩余时间精度及自动解除可靠性。
4. **系统安全隐式豁免完整性（V3）**：确保不同机型接打电话、紧急呼叫、输入法打字、通知栏与权限弹窗 100% 不被误拦。

### 决策反转触发条件（何时需要调整方案）
- 若 Phase 0 实测发现目标主力机型（如开启了 Android 17 高级保护或极严 OEM 限制）无法稳定维持 `AccessibilityService`，需提前设计降级提示或评估仅面向非受限安装渠道（Google Play / 官方应用商店）。
- 若未来计划上架 Google Play 且 `specialUse` FGS 或无障碍声明在初审遇到退回，需立即按审核反馈精简声明文本与演示视频，切勿尝试绕过审核规则。
