# 验证码圆屏视觉验收 · 2026-10-22

本次只修改 Wear 目录，Android 参考保持只读。使用本地 M3E Canvas 更新验证码列表、详情与 Steam Guard 详情，保留 28 页可编辑源文件及本地链接。Canvas 实际单页预览与跳转通过；草图和运行截图仅存于忽略的 `docs/design/`，不入库。

## 原生实现

- 列表的大码为主视觉；详情使用 Roboto Flex 800 字重、95 宽度轴、48 光学字号轴。超过 8 位使用 75 宽度轴；按实际字体测量结果缩放，单行完整展示。6／8 位数字分组，Steam 字母码保持原样；复制仍使用完整原始码。
- 倒计时使用 Google Material 3 Expressive 的官方 `LoadingIndicator` 及默认七形状序列。形状连续变换，独立秒数准确表示验证码有效期。形状动效本身是装饰，不表示网络加载；辅助功能语义提供真实剩余时间和有效期比例。没有额外进度条或轮廓环。
- Android 系统禁用动画时使用官方组件的静态确定形状。HOTP 不显示时间动画，计数器仍由显式操作推进。隐藏码不显示下一码；非法参数显示不可用且不显示倒计时。
- 字体与 SIL OFL 随应用离线打包。原生组件使用官方 Expressive API 依赖，不以自制花瓣路径冒充该组件。

## 可复现证据

- `CodePresentationTest` 新增 9 项设备检查：圆屏 6／8／10 位字形测量无溢出、物理圆屏边界、隐藏语义、非法参数、HOTP 无倒计时、Steam Guard、秒数边界和可见形状变化。
- 动效测试在真实 Wear 模拟器中逐帧捕获 Compose 渲染，32 帧覆盖多个形状，断言超过 8 个不同的倒计时区域像素结果。`scripts/render-code-motion.py` 将已捕获帧打包为 GIF，不生成或重画界面。
- 默认字号完整设备回归 30 项通过。1.3 字号执行 9 项视觉检查、3 项查看／隐藏／右滑／二维码／草稿检查，以及 3 项导入／恢复／管理流程，共验证 15 项；其中导入导航在修正测试等待页面退出后单项复查通过。
- Debug、Release（R8／资源裁剪）、JVM 82 项及 Lint 检查记录 `.local/expressive-final-verify.log`；Lint 为 0 错误、16 警告（原有配置／依赖更新提示及新增 Expressive 依赖更新提示）。
- 默认字号设备回归记录 `.local/expressive-device-final.log`；大字号记录 `.local/expressive-large-font.log` 和 `.local/expressive-import-large-final.log`。中间原有导入／恢复导航测试发生时序失败；修正测试滚动辅助方法，使触控目标进入圆屏中部再点击，支持反向查找迟到的异步列表项，并在关闭成功弹层后等待导入页退出，避免滚动退出中的页面又点击到导入入口。
- 本地动图、正常／大字号与 Steam 截图保存在 `docs/design/device/verification/`；`canvas.json`、`canvas-url.txt` 和 `canvas-render-check.json` 为可编辑草图与浏览器检查证据。

真实物理手表的电量与可访问性验收、Android 跨设备 WiFi 联调及真实 Steam 在线流程仍按 `ACCEPTANCE.md` 的清单执行。
