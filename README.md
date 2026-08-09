# WatchRemote（手表遥控）

通过 **OPPO Watch 4 Pro 手表** 控制 **手机** 的开源应用组合：手表上按一下 / 转一下表冠，手机上立即执行对应手势。

![License](https://img.shields.io/badge/license-MIT-blue.svg)
![Language](https://img.shields.io/badge/language-Kotlin-orange.svg)
![UI](https://img.shields.io/badge/UI-Compose%20%2B%20Miuix-purple.svg)

## 功能特性

- **抖音**：上滑 / 下滑 → 切换下一个 / 上一个视频（滑动手势，支持 32 位手表）
- **小说**：上一页 / 下一页 → 点击屏幕左侧 / 右侧翻页（短按点击式，长按滑动式，兼容两种翻页方式的小说 App）
- **旋转表冠**：顺时针 = 下一个（视频/页），逆时针 = 上一个；自动适配 ColorOS Watch 与标准 Wear OS 3+ 的事件通道（滚动事件 / DPAD / NAVIGATE）
- **黑屏模式**：屏幕最低亮度 + 全黑界面保持运行，转表冠仍可切视频/翻页（长按中心按钮开关，点击屏幕或按压表冠退出）
- **智能应用识别**：手机端识别前台应用并推送手表，自动选择"切视频"还是"翻页"
- **通信方式**：局域网 TCP（手机端开 TCP 服务，手表直连手机 IP），不依赖 Google 服务
- **架构**：纯 Kotlin + Jetpack Compose + Miuix；无 native 代码，产物按 32 位（armeabi-v7a）打包

```
┌──────────────┐        WiFi / 热点          ┌────────────────┐
│ OPPO Watch 4 │  ──── TCP (端口 8555) ───▶  │     手机       │
│   手表端     │   SWIPE:up / PAGE:next ...  │  手机被控端    │
│  控制端 App  │                             │  无障碍服务执行 │
└──────────────┘                             └────────────────┘
```

---

## 目录结构

```
watch-remote/
├── phone/   # 手机被控端（安装到手机）
│   └── src/main/java/com/watchremote/phone/
│       ├── MainActivity.kt      # 显示 IP、启动/停止服务、无障碍与 Shizuku 入口
│       ├── TcpService.kt        # 前台 TCP 服务（监听 8555 端口）
│       ├── GestureService.kt    # 无障碍手势服务（模拟滑动/点击）
│       └── Protocol.kt          # 命令协议定义与解析
└── watch/   # 手表控制端（安装到 OPPO Watch 4 Pro）
    └── src/main/java/com/watchremote/watch/
        ├── MainActivity.kt          # 方形屏控制界面、智能命令、黑屏模式
        ├── CrownInterceptLayout.kt  # 表冠事件拦截宿主（在 Compose 消费前拦截）
        └── TcpClient.kt             # TCP 客户端
```

## 环境要求

| 项目 | 要求 |
|---|---|
| Android Studio | Iguana (2023.2.1) 及以上（自带 JDK 17） |
| JDK | 17 |
| 手机 | Android 8.0+（API 26+，miuix 库要求） |
| 手表 | OPPO Watch 4 Pro（ColorOS Watch / Android 11）或其他 Wear OS 3+ 手表 |

> 构建时需联网下载 Gradle 8.5、Kotlin 2.0.21 与 AGP 8.2.2（`settings.gradle.kts` 已配置阿里云 Maven 镜像，`gradle/wrapper/gradle-wrapper.properties` 已把 Gradle 发行版指向腾讯云镜像，国内网络可直接构建）。

## UI 引擎

两端 UI 均使用 **Miuix**（`top.yukonga.miuix.kmp:miuix:0.2.9`，MIUI/HyperOS 风格 Compose 组件库）构建，基于 Jetpack Compose（Kotlin 2.0.21 + Compose BOM 2024.09）。手表端为深色 OLED 风格，手机端为 Miuix 浅色风格。

## 编译好的 APK

请到 [GitHub Releases](../../releases) 页面下载最新版调试 APK（自签名，可直接安装）。仓库内不提交二进制文件。

## 构建方法

### 方式一：Android Studio（推荐）

1. 用 Android Studio 打开本项目根目录（`watch-remote` 文件夹）。
2. 首次打开会自动下载 Gradle 8.5 并同步（耐心等待，右下角进度条走完）。
3. 顶部模块选择器选择 `phone` 模块 → Build APK：
   `Build → Build App Bundle(s) / APK(s) → Build APK(s)`
4. 同理选择 `watch` 模块再构建一次，得到两个 APK：
   - `phone/build/outputs/apk/debug/phone-debug.apk`
   - `watch/build/outputs/apk/debug/watch-debug.apk`
5. 将对应 APK 安装到手机 / 手表：
   - 手机：普通安装（需允许"安装未知来源应用"）
   - 手表：通过 adb 安装（见下文"安装到手表"）

### 方式二：命令行

```bash
# 在项目根目录
./gradlew :phone:assembleDebug
./gradlew :watch:assembleDebug
```

## 安装到 OPPO Watch 4 Pro（adb）

手表开启"开发者选项"（设置 → 系统 → 开发者选项），并通过蓝牙调试或 USB 调试连接：

```bash
adb connect 192.168.x.x:5555   # 手表 IP（手表开启网络调试后查看）
adb install -r watch/build/outputs/apk/debug/watch-debug.apk
```

若 `adb` 找不到手表，可先 `adb devices` 确认连接状态。

## 使用步骤

### 1. 手机端

1. **（推荐）先激活 Shizuku**（避免 ColorOS 禁用无障碍导致手势失效）：
   - 安装 Shizuku（`moe.shizuku.privileged.api`，酷安/官网），按 App 内指引用 **adb 无线调试**激活一次；
   - 打开「手表遥控·手机端」点击 **"Shizuku 授权"**，允许授权；
   - 界面显示"手势通道：Shizuku ✓"即生效（手机重启后需重新激活 Shizuku）。
2. 打开「手表遥控·手机端」，点击 **无障碍服务：未开启**，在系统无障碍设置中开启本应用的服务（Shizuku 可用时作为回退通道，也建议开启）。
3. 点击 **启动 TCP 服务**（前台通知常驻，锁屏后仍可接收命令）。
4. 记下界面显示的 **本机 IP**（如 `192.168.43.1`）。
5. **手机和手表连到同一个网络**：
   - 推荐：手机开 **个人热点**，手表连该热点；
   - 或手机与手表连同一 WiFi。
6. 打开抖音 / 小说 App，保持在前台。

### 2. 手表端

1. 打开「手表遥控」，**顶部点击 IP**（或底部"≡ 设置"）输入手机端显示的 IP（热点模式下默认 `192.168.43.1`）。
2. 点击**中心圆形按钮**连接，状态变绿「● 已连接」即成功。
3. 界面为圆形方向键布局：

```
  192.168.x.x        ● 已连接
      ┌─────────┐
      │  上滑    │       上滑/下滑 = 抖音切换视频
  ◀上一页 [连接] 下一页▶   上一页/下一页 = 小说翻页
      │  下滑    │       中心按钮 = 连接/断开
      └─────────┘
    [？]  [ ▶ ]  [ ≡ ]
```

| 操作 | 手机上的效果 |
|---|---|
| ▲ 上滑 / ▼ 下滑 | 抖音切换下一个 / 上一个视频 |
| ◀ 上一页 / 下一页 ▶（短按） | 点击屏幕左 / 右侧中部翻页 |
| ◀ 上一页 / 下一页 ▶（长按） | 滑动式翻页（适配只支持滑动翻页的小说 App） |
| ▶ 下一个（短按）/ 长按 = 上一个 | 按当前前台应用自动选择切视频 / 翻页 |
| 旋转表冠 | 顺时针下一个 / 逆时针上一个（灵敏度：每 3 格触发一次，`CROWN_STEP_THRESHOLD` 可调） |
| 中心圆形按钮 | 连接 / 断开；**长按 = 黑屏模式开关** |
| 黑屏模式 | 屏幕最低亮度 + 全黑界面，转表冠仍可用；点击屏幕或按压表冠退出 |

> 小说 App 常见两种翻页方式：**点击翻页**（短按即可）与**滑动翻页**（长按）。如果短按无反应，试长按对应按钮。

## 通信协议

文本行协议，每条命令一行，端口 **8555**：

| 命令 | 含义 |
|---|---|
| `SWIPE:up` / `SWIPE:down` | 上下滑动（抖音切视频） |
| `SWIPE:left` / `SWIPE:right` | 左右滑动（备用，滑动式翻页 App 可用） |
| `PAGE:next` / `PAGE:prev` | 点击屏幕右/左侧中部（小说翻页） |
| `TAP:50:50` | 点击屏幕百分比坐标（0-100） |
| `PING` | 心跳（返回 `PONG`） |
| `GET_APP` | 查询当前前台应用（返回 `APP:<包名>`） |
| `APP:<包名>` | 手机端主动推送：前台应用变化时通知手表 |

响应：`OK` / `PONG` / `APP:<包名>` / `ERR:<原因>`。

## 智能应用识别

手机端通过无障碍服务识别**当前前台应用**并推送给手表，手表顶部显示应用名，并让"▶ 下一个"与**旋转表冠**自动选择正确操作：

| 前台应用 | ▶ 下一个 / 表冠顺时针 | 长按 / 表冠逆时针 |
|---|---|---|
| 抖音 `com.ss.android.ugc.aweme` | 上滑（下一个视频） | 下滑（上一个视频） |
| 番茄小说 `com.dragon.read` | 从右往左滑（下一页） | 从左往右滑（上一页） |
| 阅读 `io.legado.app.release` | 从右往左滑（下一页） | 从左往右滑（上一页） |
| 其他应用 | 上滑 | 下滑 |

> 阅读类 App 的"下一个/上一个"使用**滑动翻页**（不受 App 点击区域设置影响）；圆形方向键的上一页/下一页仍为点击式（长按切滑动式）。
> 已内置上述三个常用应用；如需添加其他应用，编辑 `watch/.../MainActivity.kt` 中的 `PKG_*` 常量与 `nextCommand()/prevCommand()` 即可。

> 表冠已适配多通道（滚动事件 `ACTION_SCROLL`、方向键 `DPAD`、Wear OS `NAVIGATE` 按键），并通过 `CrownInterceptLayout` 在 Compose 消费事件**之前**拦截——这是 Compose 应用接收表冠输入的关键（Compose 的 `AndroidComposeView` 会先消费滚动/方向键，导致 Activity 层收不到）。

## 常见问题

- **连接失败**：确认手机端服务已启动、手机端显示的服务状态正常、两边同一网络、IP 无误。手机开启个人热点时，手表连热点后填 `192.168.43.1` 一般即可。
- **连接成功后点按钮提示"手机端拒绝：accessibility-not-enabled"**：手机端无障碍服务未开启，去手机端 App 点击"无障碍服务"按钮开启即可。连接本身是正常的，不需要重连。
- **状态栏显示"已连接"但滑动/翻页没反应**：先看是否弹了"手机端拒绝"提示；若没有，检查手机端无障碍服务是否被系统关闭（OPPO 手机可在"设置 → 无障碍 → 已安装的服务"确认是否被自动关闭；也可用 Shizuku 通道规避）。
- **连接后几秒就断**：手表端已内置"点按钮自动重连 + 空闲心跳保活"。若仍频繁断开：① 手机端按界面提示把本应用**锁定在最近任务**并**关闭省电/后台限制**（OPPO：设置→电池→后台耗电管理→允许后台运行），防止 TCP 服务被杀；② 点手机端"查看服务日志"确认断开时手机端发生了什么；③ 检查是否手机与手表真实处于同一网络。
- **滑动没反应**：确认手机端无障碍服务已开启（按钮显示"已开启 ✓"）。个别 App 对滑动速度敏感，可在 `GestureService.kt` 中调整 `SWIPE_DURATION_MS`（默认 120ms）与滑动起止比例（`0.78H → 0.22H`）。
- **翻页没反应**：确认小说 App 支持点击翻页；若只支持滑动翻页，改用手表端左/右滑命令（见上）。
- **表冠旋转太灵敏 / 太迟钝**：调整 `watch/.../MainActivity.kt` 中的 `CROWN_STEP_THRESHOLD`（默认 3，每转 3 格触发一次命令，数值越大越不灵敏）。
- **32 位说明**：本项目无 native 代码，APK 本质与架构无关；已在两个模块的 `build.gradle.kts` 中配置 `abiFilters = armeabi-v7a`，产物按 32 位打包。

## 安全提示

手机端 TCP 服务监听局域网所有网卡，且无鉴权。请仅在**可信局域网/个人热点**内使用，不要在公共 WiFi 开启服务。

## License

[MIT](LICENSE)
