# Monica Wear 实施与验收

仅修改 Monica for WearOS。Android 参考路径为 ../Monica-main/Monica for Android，保持只读。

## 目标

独立运行的 Wear OS 验证器和 Steam 客户端，原生圆屏单列交互、旋钮滚动、右滑返回。离线验证码优先，Steam 网络页面按账号逐层进入；敏感操作有明确信息和确认步骤。使用本地 M3E Canvas 建立可编辑设计，草图及截图只存本地。

## 验收清单

- [x] Canvas：验证器列表、验证码详情、编辑、Steam 账号、交易确认、登录请求、设备、库存、市集、配对和设置的可编辑设计；实际打开校验。
- [x] 工程：可重复构建，Wear manifest、图标、中文/英文、圆屏和 1.3 字号检查。
- [x] 验证器本地：TOTP/HOTP/Steam/Yandex/mOTP、参数与备注、搜索/收藏/类型和文件夹筛选、批量导入/备份/二维码转移、编辑/删除、当前/下一验证码、HOTP 显式递增已实现；批量移动／收藏／删除、关联链接与应用已接入；边界详见功能矩阵。
- [x] Steam 本地：业务页面、加密多文件导入、登录／激活／迁移恢复、身份信息、交易确认、库存和市场服务已接通；算法、解析、合成 HTTP 与圆屏流程测试通过。
- [x] WiFi 本地：复用 Android Noise 与 replica，控制器配对、信任、发现重连、接收及删除合并测试通过。
- [x] 安全：Keystore 加密原子写入、损坏数据不静默清空、设备锁验证、后台锁定、截图与备份保护、无秘密日志/个人演示数据。
- [x] 本地验证：Rust 42 项（未修改的基线）、JVM 82 项、设备 30 项；本次大字号额外验证 15 项（含单项复查）；Lint 0 错误／16 警告，Debug／Release 构建通过。
- [ ] 发布验收：真实 Android→物理手表 WiFi 联调、真实 Steam 账户、安全恢复、真机可访问性／电池及发行签名；保留清单。

商业可用状态必须以通过的检查和剩余限制为依据，不以界面完成或 APK 生成替代端到端验收。

## 当前进度

WearOS 起始目录为空，现已建立独立工程与 28 页本地可编辑设计。验证码、Steam、只读 WiFi 接收和本机安全主流程均已实现；新增混合库存物品批量定价出售、加密上架记录、验证码整批迁移与备份。构建与合成数据验证可复现。

按用户最新选择先完成可复现的本地／模拟器验收，保留真实账户验收清单。详细执行证据见 `verification/ACCEPTANCE.md`，功能覆盖和 Wear 取舍见 `verification/FEATURE_PARITY.md`。代码重构与本地验收已完成；不将合成数据测试或 Debug／Release 构建通过视为商业发布验收通过。

验证码视觉更新已接入：Roboto Flex 大码、Google 原生 Material 3 Expressive LoadingIndicator 连续形变及独立秒数，取消重复进度环／进度条。圆屏、长码、隐藏码与 HOTP 的实测记录见 `verification/CODE_PRESENTATION.md`。
