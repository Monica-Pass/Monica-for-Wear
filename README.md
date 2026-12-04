<h1 align="center">Monica Wear</h1>

<div align="center">

**独立运行的 Wear OS 验证器与 Steam Guard 客户端**

<p>Wear OS 3+ · TOTP / HOTP · Steam Guard · 本地加密 · Android 局域网同步</p>

[![Wear OS 3+](https://img.shields.io/badge/Wear_OS-3%2B-37E187?logo=wearos&logoColor=white)](#quick-start) [![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](#build) [![Compose for Wear OS](https://img.shields.io/badge/Compose_for_Wear_OS-Material_3_Expressive-4285F4?logo=jetpackcompose&logoColor=white)](#features) [![GPL-3.0](https://ziadoua.github.io/m3-Markdown-Badges/badges/LicenceGPLv3/licencegplv32.svg)](LICENSE.android-reference) [![Stars](https://m3-markdown-badges.vercel.app/stars/1/3/Monica-Pass/Monica-for-Wear)](https://github.com/Monica-Pass/Monica-for-Wear/stargazers) [![Issues](https://m3-markdown-badges.vercel.app/issues/1/2/Monica-Pass/Monica-for-Wear)](https://github.com/Monica-Pass/Monica-for-Wear/issues)

<a href="https://github.com/Monica-Pass/Monica-for-Wear/releases/tag/preview"><img src="https://img.shields.io/badge/Download-Development_Preview-FF6D00?style=for-the-badge" alt="Preview" height="28" /></a> <a href="https://github.com/Monica-Pass/Monica-for-Wear/releases"><img src="https://img.shields.io/github/downloads/Monica-Pass/Monica-for-Wear/total?style=for-the-badge&label=Downloads" alt="Downloads" height="28" /></a> <a href="https://github.com/Monica-Pass/Monica-for-Wear/actions/workflows/wear-preview.yml"><img src="https://img.shields.io/github/actions/workflow/status/Monica-Pass/Monica-for-Wear/wear-preview.yml?style=for-the-badge&label=Preview%20Build" alt="Preview build" height="28" /></a>

[快速开始](#quick-start) · [功能](#features) · [与 Android 同步](#sync) · [本机安全](#security) · [构建与验证](#build) · [开发预览版](#preview) · [文档](#docs) · [来源与许可](#credits)

</div>

Monica Wear 把手表当作独立的凭据客户端：验证码与 Steam Guard 都保存在手表本机，通过 Android Keystore 加密，不依赖手机常连。与 Monica Android 配对后，手表只接收验证码、含验证码的登录条目投影和 Steam maFile，手机仍是数据来源。

当前为 **1.0.0 未发布开发版**。主流程已实现；真实手机与手表联调、真实 Steam 账户在线验收仍是发布前门槛，不能以打包成功替代。

> [!IMPORTANT]
> **验收边界**：本地模拟器通过不代表真实 Steam 账户或物理设备验收已通过。预览构建虽然已用长期签名库签名，但仍是自动构建产物，不是正式发行版；正式发布前请不要把预览包当作稳定版本分发。
>
> 手表上的新增、迁移、解绑与交易操作都需要用户在对应页面明确确认；删除本机记录不会撤销 Steam 侧或 Android 侧的变更。

<a id="quick-start"></a>

## 用户先看

### Monica Wear 适合谁

- 想在手表上直接看验证码，不想每次掏手机。
- 使用 Steam Guard，希望在手表上批准登录、处理交易确认。
- 已经用 Monica Android，愿意用局域网配对把手表作为只读副端。

### 你能得到什么

- 独立验证器：TOTP、HOTP、Steam、Yandex 与 mOTP，算法和参数行为对齐 Android 实现。
- Steam Guard：离线令牌、maFile 导入、登录批准、交易确认、授权设备与市集操作。
- 本机加密存储：Android Keystore AES-GCM + AtomicFile，默认禁止系统备份与截图。
- 单向同步：配对后从 Android 接收验证码与 Steam 条目，手表编辑不回写手机。

### 快速安装

1. 打开 [preview 预发布](https://github.com/Monica-Pass/Monica-for-Wear/releases/tag/preview)，下载最新 `Monica-Wear-<架构>-<版本>.APK`。
2. 真机手表选 `arm64-v8a`，Wear 模拟器选 `x86_64`，不确定就用 `universal`。
3. 通过 `adb install -r` 安装，或在手机的 Wear OS 配套应用中分发安装。
4. 首次启动先设置设备锁，解锁后才会初始化本机数据。应用不带演示账号或密钥。

### 已知限制

- 真机联调与真实 Steam 账户在线验收尚未完成，见[验收记录](docs/verification/ACCEPTANCE.md)。
- 没有文件选择器的手表无法直接选文件，需要通过 Android 同步或粘贴导入。
- 手表是只读副端：本机收藏、文件夹、删除排除与已推进的 HOTP 计数器单独保留，其余参数可能被下一次手机快照覆盖。

<a id="features"></a>

## 手表上的操作

首页直接查看验证码，点击后查看大字当前码、下一码与剩余时间。单列滚动、旋钮滚动和系统右滑返回，使用 Wear Compose Material 3。搜索、收藏、类型和文件夹筛选放在验证码之后；长内容逐层进入，没有手机式底部导航。

验证码列表和详情使用离线内置的 Roboto Flex 可变字体，6／8 位数字分组，长码按实际字形宽度适配。TOTP 与 Steam Guard 详情使用 Google 原生 Material 3 Expressive `LoadingIndicator`，在星芒、花瓣、多边形和胶囊形状之间连续变形，旁边显示准确的剩余秒数；没有额外进度环或进度条。HOTP 保留手动推进，不显示时间指示器。系统关闭动画时显示静态形状。

## 功能

### 验证器与导入导出

- 验证器支持 TOTP、HOTP、Steam、Yandex 与 mOTP，算法和参数行为参考当前 Android 实现。支持 URI／密钥导入、编辑、备注、关联链接／应用、收藏，以及批量移动文件夹、收藏和本机删除。新增多行 URI、单张 Google migration 链接与 JSON 备份的整批导入、所选验证码 JSON 导出、设备验证后显示可扫描的永久密钥二维码。HOTP 显式确认后推进计数器，后续同步或导入不会倒退同一密钥的计数器。

### Steam Guard

- Steam 支持离线令牌、账号搜索、明文／加密 maFile 多文件或 JSON 导入（密码与 manifest）、离线密钥快速添加、文件导出、恢复码显式查看、SteamID 补全及好友代码／SteamID2/3/64 查看复制、本机文件夹筛选、登录和会话更新、二维码链接登录批准／拒绝、待确认交易的批量批准／拒绝、授权设备查看／撤销、库存分页与搜索、报价与历史、费用核对、多种物品统一及单项定价／数量出售和市集分页／撤单。
- 新增或迁移官方 Steam Guard、解除验证器、设备撤权及交易操作均需用户在对应页面明确执行。交易和出售最终结果由 Steam 返回。已有账号登录只更新会话，保留原令牌密钥。激活和迁移在独立的 Keystore 加密恢复日志中同步记录已收到的资料；退出或锁定后从 Steam → 激活恢复继续原挑战、保存完成的账号或导出恢复 maFile。删除恢复记录不撤销 Steam 侧变更。

### 文件与批量操作

- 没有文件选择器的手表会给出明确提示，可通过 Android 同步或粘贴导入。文件导出依赖手表提供系统文件保存器。
- 批量出售每批最多 25 种、100 件。每笔请求前写入加密操作记录，首笔失败即停止；发送中、成功和结果未知的记录会阻止对同一资产的再次提交，重启后仍保留。先在 Steam 市集和交易确认核对，用户再明确清除记录。清除记录不会撤单。社区交易与验证器操作关闭 HTTP 自动连接重试。新建和迁移只在 Steam 明确拒绝会话时允许刷新后重试；批量交易确认丢失响应时显示未知结果，不自动逐条重发。

与 Android 的逐项覆盖、手表交互取舍及本地证据见 [docs/verification/FEATURE_PARITY.md](docs/verification/FEATURE_PARITY.md)。

<a id="sync"></a>

## Android → Wear WiFi 同步

1. 手机和手表连接同一局域网，先为手表设置设备锁并解锁 Monica Wear。
2. 手表进入 Monica → WiFi 同步 → 配对新手机。
3. Android Monica 打开附近设备同步，扫描手表显示的临时二维码。配对只建立信任，不覆盖手机数据库。
4. 配对后，在手机发起对应设备的同步，在手表点击该手机接收。保持同步页在前台。
5. 收到删除时，手表先显示删除审阅，可以应用删除或保留副本。显示完成前，双方必须完成处理确认。

使用 Android 原有协议 2、Noise NNpsk0 加密认证与加密 replica 数据格式。首次配对采用 Android 同样的 `pairing-only-v1`；后续手表采用 receive-only，不把手表编辑写回手机。支持 multicast 和已知地址探测，依次尝试多个网卡地址。跨模拟器联调与复现脚本见 [WiFi 联调记录](docs/verification/WIFI_EMULATORS.md)。

手表与手机按同一设备 ID 规则分配连接／监听角色；手机稍晚准备好数据时，手表继续发现对应的已配对会话。

只有验证码、含验证码的登录条目投影和 Steam maFile 会保存到手表。其他密码条目不会进入手表数据库。为兼容手机现有完整快照，接收过程中可能暂存加密的无关附件；会话结束后清理。手表限制单个传输文件为 64 MiB、整个传输为 128 MiB，本地加密数据上限为 16 MiB。超限会失败，不显示假成功。

手机是同步条目的数据来源。手表的参数或名称编辑可能被下次手机快照更新；本机收藏、文件夹、删除排除及已推进的 HOTP 计数器另行保留。本机删除不会解除 Steam Guard，也不会删除手机数据。HOTP 在多设备使用时仍需注意服务端计数器的协调。

<a id="security"></a>

## 本机安全

设备凭据验证后才能加载数据。数据使用 Android Keystore AES-GCM 与 AtomicFile 保存，损坏或密钥不可用时保留原文件并报错。默认禁止系统备份与截图；安装后没有演示账号或密钥。

应用锁入口保护整个 Monica，验证码、Steam、同步和设置均在解锁后进入。入口采用居中品牌、锁形徽记与单一解锁按钮；支持未设置设备锁、验证等待、取消与读取失败重试，并适配大字号和旋钮滚动。实现与验收见[应用锁入口验收](docs/verification/APP_LOCK.md)。

离开应用或息屏会锁定。系统凭据验证期间保留当前流程；用户主动打开文件选择器时最多保留两分钟，超时或息屏仍锁定。验证码剪贴板标记为敏感，并在进程存活时于 30 秒后清除。错误与同步日志不输出令牌、邀请码或密码。

<a id="build"></a>

## 构建与验证

需要 JDK 17、Android SDK、NDK 28.2.13676358、Rust 1.85+ 和 `aarch64-linux-android`、`x86_64-linux-android` 两个 Rust target。设置本项目 `local.properties` 的 `sdk.dir`。

```powershell
# Windows：所有缓存和临时文件位于本项目目录，自动编译两个 ABI 的 JNI
./scripts/verify.ps1

# 另在已经启动的专用测试设备上执行设备测试
./scripts/verify.ps1 -Device emulator-5560
```

脚本检查 Rust 测试、JVM 测试、Lint、Debug／Release 打包；指定 Device 后安装测试构建并执行设备测试。Release 默认未签名，不复制安装包到其他目录，也不执行发布或推送。设计、测试资料与缓存仅写入 Wear 目录；Android 参考目录保持只读。

Windows 原生脚本 `scripts/build-native.ps1` 的 NDK 路径写死为 `D:/AndroidSDK/ndk/28.2.13676358`，迁移环境时在其中调整。非 Windows 主机（含 CI）使用等价的 `scripts/build-native.sh`：按 `ANDROID_NDK_HOME`／`ANDROID_NDK_LATEST_HOME`／`$ANDROID_HOME/ndk` 顺序探测 NDK。Gradle 按主机类型自动选择脚本，`-PskipNativeBuild=true` 用于复用已生成的 `app/src/main/jniLibs`。

产物统一命名为 `Monica-Wear-<架构>-<versionName>.APK`，未签名构建追加 `-unsigned`，Debug 追加 `-debug`。

<a id="preview"></a>

## 开发预览版（自动发布）

[`.github/workflows/wear-preview.yml`](.github/workflows/wear-preview.yml) 与 Android 主仓库的预览流程一致：推送 `main` 且改动涉及 `app/`、`native/` 或构建脚本时，自动构建签名 Release APK（`arm64-v8a`、`x86_64`、`universal`），并覆盖发布到 [preview 预发布](https://github.com/Monica-Pass/Monica-for-Wear/releases/tag/preview)；PR 只做无签名构建验证。

- 每次构建写入 `versionName=1.0.0-build.yyyyMMddHHmm`，`versionCode` 固定为 1，同签名下预览包可互相覆盖，便于回滚。
- 签名材料来自仓库 Secrets（`DEBUG_KEYSTORE_BASE64`、`DEBUG_STORE_PASSWORD`、`DEBUG_KEY_ALIAS`、`DEBUG_KEY_PASSWORD`），别名 `monicawear`；本地可用 `-PmonicaSigningStoreFile` 等参数或 `MONICA_SIGNING_*` 环境变量复现同一签名。
- 旧资产在每次发布前删除，release 页面只保留最新一组 APK。

<a id="docs"></a>

## 文档

| 文档 | 内容 |
| --- | --- |
| [docs/IMPLEMENTATION.md](docs/IMPLEMENTATION.md) | 实施范围与验收要求 |
| [docs/verification/ACCEPTANCE.md](docs/verification/ACCEPTANCE.md) | 真实在线验收清单 |
| [docs/verification/FEATURE_PARITY.md](docs/verification/FEATURE_PARITY.md) | Android → Wear 功能覆盖核对 |
| [docs/verification/WIFI_EMULATORS.md](docs/verification/WIFI_EMULATORS.md) | WiFi 跨模拟器联调与复现脚本 |
| [docs/verification/APP_LOCK.md](docs/verification/APP_LOCK.md) | 应用锁入口验收 |
| [docs/verification/CODE_PRESENTATION.md](docs/verification/CODE_PRESENTATION.md) | 验证码圆屏视觉验收 |
| [docs/verification/OTP_CREATION.md](docs/verification/OTP_CREATION.md) | 验证码新建保存修复 |

本地可编辑 Canvas 的 JSON 和链接保存在 `docs/design/canvas.json` 与 `docs/design/canvas-url.txt`，使用 `http://127.0.0.1:5186/`，不访问在线编辑器。Canvas 展开滚动内容；圆形裁切与大字号以 Wear OS 实际渲染为准。草图和截图不入库。

<a id="credits"></a>

## 来源与许可

Steam 服务、算法、导入器和原生 LAN transport 来自用户指定的 Monica Android 只读参考。保留 [LICENSE.android-reference](LICENSE.android-reference)。Wear 的存储、界面、原生 JNI 桥与只读数据投影在此项目中实现。`scripts/import-reference.py` 和登录导入脚本仅记录初次移植方式，再次运行会覆盖 Wear 适配，日常构建不执行它们。

Roboto Flex 来自 Google Fonts，SIL Open Font License 随应用保存在 `app/src/main/assets/licenses/RobotoFlex-OFL.txt`。Expressive `LoadingIndicator` 使用官方 Material 3 组件，没有复制其绘图源码。
