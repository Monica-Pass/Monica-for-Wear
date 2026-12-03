# Android → Wear WiFi 跨模拟器联调

日期：2026-10-22。只修改 Wear 工程，Android 参考目录只读，未替换手机上的 Monica 安装包，未清空任一应用数据。

结果：两个主动连接角色各 11 组场景断言通过，两端各 1 项 instrumentation 测试成功；安全／JNI 设备回归 4 项、JVM 87 项、Rust 42 项通过，Debug／Release 构建通过，Lint 0 错误／16 条既有警告。手表主动连接一轮耗时 110.966 秒，手机主动连接一轮耗时 56.789 秒（手表端测试时长，不含安装与手机冷启动）。

## 环境与测试层级

| 端 | 复用 AVD | 系统 | 应用 | WiFi 地址 |
| --- | --- | --- | --- | --- |
| 手机 | Monica_Issue136_API_32 / emulator-5554 | Android 32 x86_64 | takagi.ru.monica，1.0.321-26102112-45 | 10.0.2.16 |
| 手表 | Monica_Wear_API36 / emulator-5560 | Wear OS 6 / API 36，圆屏 384×384 | ru.monica.wear，当前 Debug | 10.0.2.17 |

Emulator 37.1.11 的共享 AndroidWifi 网络，双向 ping 各 2 次无丢包。数据直接经过两个模拟器的 WiFi 网卡；未使用 adb forward、adb reverse 或本机回环代理传输同步内容。

Android 测试工具注入**已安装的真实 Android Debug 应用**，运行它的 `DeviceSyncCoordinator`、`DevicePasswordSyncProvider`、Room／Steam repository、Keystore 与 JNI。注入独立的内存数据库、独立的配对偏好和 replica 路径，不访问已有账号记录。Android 类只作 compileOnly ABI 引用，未复制其实现到测试 APK。手表运行生产 `WearLanSync`、JNI、投影、合并和 `WearRepository`，使用独立加密测试存储。

主机只转交配对邀请文本与场景指令。配对走与二维码相同的 invitation 协议，但**没有测试相机扫码、设置页点击、真实系统凭据解锁或物理路由器**。测试中调用 `SessionManager.markUnlocked()` 开启独立测试会话；生产应用锁没有后门。加密存储重载已测，不把它表述为完整进程重启验收。

## 覆盖内容

1. 首次配对只交换信任；此时手表 OTP 与 Steam 列表为空。
2. 手机发起后手表接收：TOTP、SHA256／8 位／60 秒、自带计数器的 HOTP、密码条目内关联 OTP；验证 RFC 固定时间码与 HOTP 固定计数器码。
3. 核对分类、备注、收藏、关联链接与关联应用；密码正文不进入手表 OTP 源记录。
4. Steam 核对 SteamID、设备 ID、shared／identity secret、access／refresh token、撤销码、token GID、分类和 maFile 未知字段；确认交易确认与登录批准能力可用。凭据均为合成，不访问 Steam 服务。
5. 重载手表加密存储后无需再次配对，信任密钥与条目 ID 稳定；手机修改备注后同步更新，不产生重复。
6. 手机软删除 OTP，手表先选择保留，再选择同步删除；重复同步幂等。
7. 删除审阅期间执行与应用锁相同的 cancel + clearMemory，不提交待确认快照；重新打开存储并重试。
8. 真实关闭手表模拟器 WiFi，检查没有假成功、原数据不变、操作能取消；恢复 WiFi 后沿用信任同步。
9. 取消尚未连接的新配对，不改变已配对手机与本机数据。

跨设备脚本分别强制手表主动连接、手机主动连接两种角色。每次手机处理同步指令前延迟 2.5 秒，确保覆盖手表先开始接收、手机稍后才监听的场景。具体已执行结果与断言分组见 `wifi-emulator-results.json`。

## 发现及修复

- 手表原来只发现一次，未找到手机就进入监听。手机也按设备 ID 规则监听时会相互等待。把原设备回归改成“手表先发现，2.5 秒后手机监听”，旧实现 20 秒超时；修复后 8.074 秒通过（含配对）。手表现在与 Android 使用相同的设备 ID 排序确定连接／监听角色，连接方持续发现；同时核对保存的 pair ID，发现和传输超时显示失败。
- 原生投影丢弃 OTP `is_favorite` 与 Steam `folder`。扩展原生回归断言后复现失败，补全白名单与 Kotlin 映射后通过；仍排除密码等无关字段。42 项原生测试全部通过。
- 最初测试夹具错误地加密了 Android 本来以明文模型保存的 OTP 备注，导致收到密文。按实际 Android 数据模型修正夹具，没有修改 Android 实现，也没有把它当作 Wear 协议修复。

## 复现

两台指定模拟器应已启动、解锁并连上同一个 AndroidWifi。测试脚本不创建、清空或重启 AVD。Android 已安装调试包的签名与本地预编译 Kotlin 类必须匹配；使用其标准 debug keystore，默认只读 `~/.android/debug.keystore`。自定义调试签名可向 Gradle 传 `-PphoneDebugKeystore=<path>`。

从 Wear 根目录运行：

```powershell
./scripts/prepare-phone-interop.ps1
./scripts/test-wifi-interop.ps1 -ConnectionRole WatchConnects -EvidenceName wifi-watch-connects
./scripts/test-wifi-interop.ps1 -ConnectionRole PhoneConnects -EvidenceName wifi-phone-connects
```

准备脚本只读 Android 已有 `app/build/tmp/kotlin-classes/debug`，在 Wear `.local` 下生成 ABI jar，并在 Wear 构建。不会在 Android 参考目录运行 Gradle。`phone-interop` 只在 `-PphoneInterop=true` 时加入构建，不进入 Wear 应用或 Release。

脚本安装手机测试工具与当前 Wear Debug／测试包，不替换手机 Monica。每次运行只清理两端专用 `cache/wear-wifi-interop`。日志保存在 `.local/<EvidenceName>/`，配对密钥不写入导出的阶段日志和结果文档。测试临时邀请只留在模拟器专用控制文件，收尾清理。

独立延迟发现回归：

```powershell
adb -s emulator-5560 shell am instrument -w -r `
  -e class 'ru.monica.wear.SecurityAndSyncTest#watchControllerPairsAndReceivesThroughTrustedDiscovery' `
  ru.monica.wear.test/androidx.test.runner.AndroidJUnitRunner
```

## 剩余设备验收

仍需真实手机／手表验证扫码配对、物理路由器组播和客户端隔离、换网／DHCP 地址变化、完整应用进程重启、息屏与系统后台限制、大数据／存储不足。真实 Steam 账户能力另按 `ACCEPTANCE.md` 验证。本记录不宣称这些场景已通过。
