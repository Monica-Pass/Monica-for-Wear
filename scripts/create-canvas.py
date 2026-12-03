import json, zlib, base64
from pathlib import Path

root = Path(__file__).resolve().parents[1]
out = root / 'docs/design'
out.mkdir(parents=True, exist_ok=True)
doc = dict(groups=[], frames=[], paletteKey='purple', dynamicColor=False, frame='phone', platform='android', title='Monica Wear · wrist first', brief='Wear OS 原生单列信息架构。192–240dp 圆屏，Canvas 展开滚动内容。旋钮滚动，右滑返回。验证码优先；Steam 逐级深入而非手机式底部导航。全部示例为虚构数据。', theme=dict(dark=True, bothModes=False, contrast='standard', font='roboto', emphasized=False, shape='full', motion='expressive'))
n = 0
def screen(key, title, note, controls):
    global n
    x = (n % 4) * 320; y = (n // 4) * 570; n += 1
    doc['frames'].append(dict(id=key, name=title, x=x, y=y, w=280, h=500, note=note, bg='surface', swipe=dict(right='back')))
    py = y + 24
    def item(kind, label, supporting='', icon=None, to=None, **extra):
        nonlocal py
        identity = key + '-' + str(len(doc['groups']))
        it = dict(id=identity+'-item', kind=kind, label=label, icon=icon, variant='filled', size=18 if kind=='text' else 248)
        it.update(extra)
        if supporting: it['supporting']=supporting
        if to: it['action']=dict(to=to, transition='slide')
        doc['groups'].append(dict(id=identity, x=x+16, y=py, axis='y', items=[it]))
        py += max(30, it['size']*1.3+8) if kind=='text' else dict(searchBar=64, listItem=76, button=64, textField=64, select=64, linearProgress=24).get(kind,64)
    item('text', title, size2=24)
    for control in controls: item(**control)
def c(kind,label,**kw): return dict(kind=kind,label=label,**kw)
screen('codes','验证码','首页三页官方 Wear M3E HorizontalPagerScaffold：第 0 页（左页）为验证码列表（含 M3E 胶囊搜索栏、筛选、添加与 Monica 入口），第 1 页（默认中间页）为独立全屏旋转表盘并内置 VerticalPager 上下滑动切换所有验证码，第 2 页（右页）为当前码工具菜单。',[c('listItem','123 456',supporting='Example · work@example.test · 20s',icon='vpn_key',to='code'),c('listItem','9GR2B',supporting='Steam · Watch demo · 12s',icon='sports_esports',to='account'),c('searchBar','搜索验证码',icon='search',to='search'),c('button','添加验证码',icon='add',to='edit'),c('button','Monica',icon='apps',to='menu')])
screen('code','Example','独立全屏表盘页（默认中间第 1 页，内置官方 VerticalPagerScaffold + VerticalPageIndicator 上下滑动切换各验证码）：整屏只显示旋转 Cookie12Sided 花边表盘、官方 12 段 SegmentedCircularProgressIndicator、静止居中自适应 Roboto Flex 验证码（点按即复制）、左上五边形图标小形状、右下官方 Material 3 LoadingIndicator 连续形变倒计时小形状、底部账号胶囊与弧形页码指示点；左页唤出验证码列表，右页进入精简工具菜单（Next 码、三联 ButtonGroup [复制/隐藏显示/收藏]、编辑、转移二维码、删除，无重复大卡片）。',[c('text','123 456',size=42,bold=True),c('loadingIndicator','旋转花边表盘与形变倒计时',size=56,note='独立表盘页上下切码，左页唤出列表，右页进入精简工具菜单。'),c('text','20s',size=14),c('text','watch@example.test',size=13),c('text','Next  654 321',size=15),c('button','编辑与管理',icon='edit',to='edit')])
screen('search','搜索与筛选','使用 Wear 系统输入；支持收藏、类型与文件夹。搜索结果仍可进入详情。',[c('textField','名称或账号',icon='search'),c('select','文件夹',tabs=[dict(label='全部',icon='folder')]),c('listItem','仅收藏',icon='star',switch=True,checked=False),c('listItem','Example',supporting='work@example.test',icon='key',to='code')])
screen('edit','添加验证码','新建与编辑共用，每项输入均配备官方 MaterialShapes 图标徽章。导入纯密钥保留名称、账号及其他草稿。保存前明确提示名称、永久密钥与 OTP 参数问题；本地写入失败不误报网络问题。',[c('button','导入 URI 或密钥',supporting='保留已填名称与账号',icon='qr_code_scanner'),c('textField','名称',supporting='名称或账号至少填写一项',icon='badge'),c('textField','账号',icon='person'),c('textField','密钥',supporting='Base32 永久密钥，不是六位验证码',icon='key'),c('select','类型与算法',tabs=[dict(label='TOTP · SHA1',icon='key')]),c('text','密钥格式无效，请检查永久密钥及类型。',size=14,textColor='primary'),c('button','保存',icon='check')])
screen('menu','Monica','功能目录顶部设 Cookie12Sided 盾牌标题与官方 Wear M3E 三联快捷 ButtonGroup（验证码 / Steam / 锁定），下方 7 项菜单全部配备不同官方 MaterialShapes 多边形图标徽章与条目数量提示；右滑返回验证码。',[c('listItem','验证码',icon='key',to='codes'),c('listItem','Steam',icon='sports_esports',to='steam'),c('listItem','WiFi 同步',icon='sync',to='sync'),c('listItem','安全与显示',icon='settings',to='settings'),c('button','添加或导入',icon='add',to='edit')])
screen('steam','Steam 账号','Clover4Leaf 主题色图标标题；每个账号展示本地令牌和能力状态，无账号时展示双层 M3E 插画。无会话可离线看码；不假装在线可用。',[c('listItem','Watch demo',supporting='Steam Guard · 22 秒',icon='sports_esports',to='account'),c('button','导入 maFile',icon='file_open'),c('button','登录与添加',icon='login')])
screen('account','Watch demo','独立 Steam Guard 表盘页（HorizontalPagerScaffold 第 0 页）：整屏只显示薄荷青 tertiaryContainer 旋转花边表盘、左上游戏手柄五边形小形状、右下官方形变倒计时小形状与底部状态胶囊；左滑进入第 1 页 Steam 工具菜单（Next 令牌、三联快捷 ButtonGroup、交易确认、登录请求、授权设备、库存市集与账号管理），右滑回表盘。',[c('text','9GR2B',size=42,bold=True),c('loadingIndicator','旋转花边表盘与形变倒计时',size=56),c('text','12s',size=14),c('text','Steam Guard',size=13),c('listItem','交易确认',supporting='逐条核对后批准或拒绝',icon='check_circle',to='confirmations'),c('listItem','登录请求',icon='login',to='logins'),c('listItem','库存与市集',icon='inventory_2',to='inventory'),c('listItem','授权设备',icon='devices',to='devices')])
screen('confirmations','交易确认','列表进入详情；显示对象、类型、时间及全部描述，逐条/已选批量确认并再次确认，网络失败保留选择。',[c('listItem','市集上架',supporting='Example item · 请核对详情',icon='sell'),c('button','批准所选',icon='check'),c('button','拒绝所选',icon='close'),c('button','刷新',icon='refresh')])
screen('logins','登录请求','显示登录设备、地区、时间，明确批准/拒绝。二维码以手机转来的链接输入，手表不假设有摄像头。',[c('listItem','浏览器登录',supporting='系统 · 地区 · 时间',icon='computer'),c('button','核对并批准',icon='check'),c('button','拒绝',icon='close'),c('button','输入二维码链接',icon='qr_code')])
screen('inventory','库存与市集','游戏选择→物品→报价→数量与价格→费用和实得预览→确认出售。市集支持分页查看与确认撤单。',[c('select','游戏',tabs=[dict(label='选择库存游戏',icon='sports_esports')]),c('listItem','Example item',supporting='可出售 · 数量 1',icon='inventory_2'),c('button','价格与出售',icon='sell'),c('button','我的上架',icon='storefront')])
screen('devices','授权设备','显示设备标识、最近使用与位置，撤销前设备锁验证与二次确认。',[c('listItem','Example PC',supporting='最近使用 · 地区',icon='computer'),c('button','查看与撤销授权',icon='logout'),c('button','刷新',icon='refresh')])
screen('sync','WiFi 同步','Sunny 图标标题与 M3E 同步状态卡（同步中使用官方 ContainedLoadingIndicator 与 Wear LinearProgressIndicator）；二维码配有圆角白底主色边框容器。Android 扫描手表二维码配对，同一局域网 Noise 认证加密传输。',[c('button','显示配对二维码',icon='qr_code'),c('listItem','已配对的手机',supporting='上次同步时间',icon='phone_android'),c('button','从手机同步',icon='sync'),c('text','验证码与 Steam 账号在手表本地加密保存。',size=14)])
screen('settings','安全与显示','Flower 图标标题、Pentagon 安全说明卡、官方 Wear M3E SwitchButton（默认隐藏验证码）、全部带多边形图标徽章的设置项及 SoftBurst 错误态清除按钮。所有触控目标至少 48dp。',[c('listItem','后台自动锁定',icon='lock',switch=True,checked=True),c('listItem','隐藏验证码',icon='visibility_off',switch=True,checked=False),c('listItem','时间校正',icon='schedule'),c('button','锁定',icon='lock'),c('button','清除本机数据',icon='delete_forever')])
screen('sale','出售物品','先核对价格与费用，再确认出售数量。实际金额来自 Steam 钱包；显示币种，实收和买家支付分开。操作后引导到交易确认。',[c('text','Example item',size=20),c('listItem','市场报价',supporting='最低 / 中位 / 历史',icon='monitoring'),c('select','定价方式',tabs=[dict(label='手动实收',icon='payments')]),c('textField','每件实收'),c('textField','数量'),c('listItem','费用预览',supporting='买家支付 / 手续费 / 总实收',icon='receipt_long'),c('button','核对并出售',icon='sell')])
screen('market','我的市集上架','分页查看我的上架，支持本页多选。撤销前核对物品名称，保留失败条目供重试。',[c('listItem','Example item',supporting='实收 / 手续费',icon='sell',switch=True,checked=False),c('button','撤销所选上架',icon='remove_shopping_cart'),c('button','下一页',icon='chevron_right'),c('button','刷新',icon='refresh')])
screen('signin','Steam 登录','手表键盘逐项输入；密码不保存。已有账号只更新会话。新建或迁移验证器先确认，验证挑战支持邮件、令牌码、其他设备批准与二维码。',[c('textField','Steam 账号名'),c('textField','密码'),c('button','登录',icon='login'),c('button','二维码登录',icon='qr_code'),c('listItem','验证挑战',supporting='邮件 / Steam Guard / 其他设备批准',icon='verified_user'),c('button','取消登录',icon='close')])
screen('batch-select','选择批量出售物品','进入库存后显式开启多选；搜索和翻页保留选择。仅允许可出售且没有未核对上架记录的物品。进入下一步前显示数量。',[c('searchBar','搜索库存物品',icon='search'),c('listItem','Example A',supporting='可出售 · 已选',icon='inventory_2',switch=True,checked=True),c('listItem','Example B',supporting='可出售 · 已选',icon='inventory_2',switch=True,checked=True),c('button','定价 2 种物品',icon='sell',to='batch-pricing'),c('button','退出多选',icon='close')])
screen('batch-pricing','批量定价与核对','Wear 单列逐项核对。统一报价策略，可覆盖单项价格和数量；缺报价不提交。明细列出每件实收、买家支付、总金额，用户确认后串行上架。',[c('select','统一定价方式',tabs=[dict(label='最低售价',icon='payments')]),c('listItem','Example A ×1',supporting='实收 1.00 · 买家支付 1.15',icon='edit'),c('listItem','Example B ×2',supporting='实收 2.00 · 买家支付 2.30',icon='edit'),c('listItem','合计实收',supporting='5.00 · 3 件 · USD',icon='receipt_long'),c('button','核对并出售',icon='sell'),c('button','返回选择',icon='arrow_back')])
screen('sale-results','上架结果与恢复','请求前持久记录，避免重启或连接中断后自动重发。区分已上架、明确拒绝、结果未知；首个失败即停止后续请求。未知结果先去市集与交易确认核对，用户明确清除记录后才能再次出售相同资产。',[c('listItem','Example A',supporting='已上架 · 待交易确认',icon='check_circle'),c('listItem','Example B',supporting='结果未知 · 请先核对 Steam',icon='help'),c('button','查看我的上架',icon='storefront',to='market'),c('button','查看交易确认',icon='verified_user',to='confirmations'),c('button','已核对，清除此记录',icon='delete')])
screen('otp-transfer','验证码导入与备份','手表无摄像头假设。文件或系统输入导入，多条 URI 和单张 Google migration 二维码链接；先核对名称再一次性保存。便携 JSON 保留全部参数和备注；导出前设备验证。',[c('button','导入文件',icon='file_open'),c('button','输入 URI / migration 链接',icon='input'),c('listItem','待导入 2 个验证码',supporting='Example A · Example B',icon='key'),c('button','核对并导入',icon='check'),c('button','导出验证码备份',icon='save')])
screen('otp-qr','转移单个验证码','二维码包含永久密钥，独立页面按需显示。生成失败明确提示使用 JSON 备份；mOTP PIN 仅在用户确认后包含。不要把验证码秘密当短期配对二维码。',[c('text','Example · watch@example.test',size=18),c('listItem','密钥二维码',supporting='扫码导入至另一个验证器',icon='qr_code_2'),c('text','含永久密钥，请只让可信设备扫描。',size=14),c('button','隐藏并返回',icon='visibility_off')])
screen('steam-info','Steam 账号资料','好友代码、SteamID2/3/64、账号名与设备标识可核对和复制。恢复码默认隐藏，设备锁验证后显式显示；不用一般账号密码同步代替令牌。',[c('listItem','Steam 账号名',supporting='watch_demo',icon='person'),c('listItem','好友代码 / SteamID2/3/64',supporting='可查看与复制各身份格式',icon='badge'),c('listItem','设备标识',supporting='android:…',icon='watch'),c('button','显示恢复码',icon='key'),c('button','隐藏并返回',icon='visibility_off')])
screen('guard-recovery','Steam 激活恢复','启动激活前验证恢复存储可写。返回令牌资料后在网络线程立即加密保存；后台锁定不丢弃恢复资料。区分待激活、迁移待验证、已经完成。用户先恢复现有流程，再考虑重新添加。',[c('listItem','Watch demo',supporting='待输入短信激活码 · 已保存恢复资料',icon='verified_user',to='guard-resume'),c('listItem','Another account',supporting='激活已完成 · 待保存到账户',icon='check_circle'),c('button','刷新恢复记录',icon='refresh'),c('text','不会因退出页面自动删除恢复资料。',size=14)])
screen('guard-resume','继续激活','恢复短信／邮件挑战，不重新创建 Guard。显示恢复码和导出由设备凭据保护。保存完成后才移除恢复记录；放弃只删除本机记录，不声称撤销 Steam 侧变更。',[c('text','Watch demo · 待激活',size=20),c('button','输入短信或邮件代码',icon='input'),c('button','保存已完成的令牌',icon='save'),c('button','导出恢复 maFile',icon='file_download'),c('button','已核对，删除本机恢复记录',icon='delete')])
screen('mafile-import','导入 Steam 文件','Wear 分步输入：选一个或多个 maFile → 可选 manifest → 密码 → 预览账号 → 一次性保存。文件名从提供器读取以匹配加密 manifest。失败整批不写入；重复不静默替换。',[c('button','选择 maFile 文件',icon='file_open'),c('button','选择 manifest（加密文件）',icon='description'),c('textField','解密密码',icon='lock'),c('button','解析并预览',icon='visibility'),c('listItem','Watch demo',supporting='离线令牌 / 在线功能',icon='sports_esports'),c('button','核对并导入',icon='check')])
screen('otp-manage','批量管理验证码','Wear 单列显式选择；搜索筛选不丢已选项，最多 256 条。批量收藏、移动文件夹和删除本机副本；提交前列出账号，设备验证后一次性写入。手机来源的本地文件夹覆盖在后续同步保留。',[c('searchBar','名称或账号',icon='search'),c('listItem','Example A',supporting='work@example.test · 已选',icon='key',switch=True,checked=True),c('listItem','Example B',supporting='personal@example.test',icon='key',switch=True,checked=False),c('button','移到文件夹',icon='drive_file_move'),c('button','收藏所选',icon='star'),c('button','删除所选本机副本',icon='delete')])
screen('steam-organize','Steam 本机管理','手表使用本机文件夹筛选与逐账号重命名，不缩小手机的分栏布局。离线账号可补全 SteamID，保留同一密钥；在线动作需有效身份密钥与会话。二维码登录可明确批准或拒绝。',[c('select','文件夹',tabs=[dict(label='全部 / Work',icon='folder')]),c('textField','本机文件夹'),c('button','补全 SteamID',icon='badge'),c('button','批准二维码登录',icon='check'),c('button','拒绝二维码登录',icon='close')])
screen('locked','Monica','整个 Monica 的锁定入口。192dp 圆屏：20sp 品牌、旋转 Cookie12Sided 花边锁定徽记与左上五边形盾牌角标、圆角状态胶囊（应用已锁定）和 64dp 主按钮。按钮明确标注使用手表 PIN／图案，点按后由 Wear OS 显示系统凭据界面。',[c('iconButton','锁定徽记',icon='lock',size=64,variant='tonal'),c('text','应用已锁定',size=20),c('button','解锁应用',supporting='手表系统锁',icon='lock_open',to='lock-verifying')])
screen('lock-verifying','Monica','系统验证中使用 Google LoadingIndicator，按钮禁用。PIN 输入、图案输入、输错限制由 Wear OS 管理；应用只接受系统成功结果。',[c('loadingIndicator','验证手表锁',size=64),c('text','验证中…',size=20),c('button','请稍候',supporting='系统验证',icon='lock',disabled=True)])
screen('lock-opening','Monica','系统验证成功后再读取加密数据；不额外延迟进入应用。成功打开后轻触反馈。加载阶段仍不可重复点按。',[c('loadingIndicator','读取数据',size=64),c('text','正在打开…',size=20),c('button','请稍候',supporting='读取数据',icon='lock',disabled=True)])
screen('lock-cancelled','Monica','取消系统验证后保持整个应用锁定，不读取数据。按钮给出明确的重新验证动作和取消反馈；不自动再次弹出系统界面。',[c('iconButton','锁定徽记',icon='lock',size=64,variant='tonal'),c('text','应用已锁定',size=20),c('button','重新验证',supporting='验证已取消',icon='refresh',to='lock-verifying')])
screen('lock-verification-failed','Monica','系统验证无法启动或返回异常时提示验证未完成，不误报数据库损坏。应用保持锁定，用户可再次验证。',[c('iconButton','锁定徽记',icon='lock',size=64,variant='tonal'),c('text','验证未完成',size=20),c('button','重新验证',supporting='手表系统锁',icon='refresh',to='lock-verifying')])
screen('lock-setup','Monica','未设置手表锁时只提供一个有效主操作。跳转系统安全设置，返回即刷新设备锁状态；不展示无效的解锁按钮。',[c('iconButton','锁定徽记',icon='lock',size=64,variant='tonal'),c('text','先设置手表锁',size=20),c('button','设置锁',icon='settings',to='locked'),c('text','在系统设置中创建 PIN 或图案，再返回解锁。',size=14)])
screen('lock-error','Monica','读取失败保留原始文件，明确重试。错误详情在按钮之后可滚动阅读；重试仍经过系统验证。',[c('iconButton','锁定徽记',icon='lock',size=64,variant='tonal'),c('text','无法读取数据',size=20),c('button','重新解锁',icon='refresh',to='lock-verifying'),c('text','原始文件已保留。请检查设备密钥或恢复备份。',size=14)])
# Centre the lock entry in its expanded Canvas frame. Actual round layout is verified on Wear.
for key in ('locked','lock-verifying','lock-opening','lock-cancelled','lock-verification-failed','lock-setup','lock-error'):
    frame=next(f for f in doc['frames'] if f['id']==key)
    for g in (g for g in doc['groups'] if g['id'].startswith(key+'-')):
        it=g['items'][0]
        if it['kind'] in ('iconButton','loadingIndicator'):
            g['x']=frame['x']+108
        elif it['kind']=='text' and len(it['label'])<14:
            it.update(bold=True,textColor='primary' if it['label']=='Monica' else 'onSurface')
            g['x']=frame['x']+(frame['w']-len(it['label'])*it['size']*(.6 if it['label']=='Monica' else 1))/2
# Canvas buttons have a single label slot; show the native button's secondary label as
# an adjacent editable text component so the unlock method is visible in previews too.
for g in list(doc['groups']):
    it=g['items'][0]
    if g['id'].startswith(('locked-','lock-')) and it['kind']=='button' and it.get('supporting'):
        frame=next(f for f in doc['frames'] if g['id'].startswith(f['id']+'-'))
        label=it['supporting']; identity=g['id']+'-method'
        doc['groups'].append(dict(id=identity,x=frame['x']+(frame['w']-len(label)*14)/2,y=g['y']+62,axis='y',items=[dict(id=identity+'-item',kind='text',label=label,size=14,icon=None,variant='filled',textColor='onSurfaceVariant')]))
# Centre the code hero; keep the seconds beside the existing expressive shape component.
for key in ('code','account'):
    frame=next(f for f in doc['frames'] if f['id']==key)
    groups=[g for g in doc['groups'] if g['id'].startswith(key+'-')]
    timer=next(g for g in groups if g['items'][0]['kind']=='loadingIndicator')
    timer['x']=frame['x']+(frame['w']-96)/2
    for g in groups:
        it=g['items'][0]
        if it['kind']=='text':
            if it['label'] in ('20s','12s','22 秒后更新'):
                it.update(size=14,bold=True,textColor='primary')
                g['x']=timer['x']+62; g['y']=timer['y']+18
            else:
                g['x']=frame['x']+max(16,(frame['w']-len(it['label'])*it['size']*.53)/2)
            if it['size']>=36: it['textColor']='primary'
edit_groups=[g for g in doc['groups'] if g['id'].startswith('edit-')]
edit_frame=next(f for f in doc['frames'] if f['id']=='edit')
for i,g in enumerate(edit_groups):
    g['y']=edit_frame['y']+24+i*55
raw = json.dumps(doc, ensure_ascii=False, separators=(',',':')).encode()
(out/'canvas.json').write_text(json.dumps(doc,ensure_ascii=False,indent=2),encoding='utf-8')
packed=base64.urlsafe_b64encode(zlib.compress(raw)[2:-4]).decode().rstrip('=')
(out/'canvas-url.txt').write_text('http://127.0.0.1:5186/?project=monica-wear-20261022#docz='+packed,encoding='utf-8')
print('Canvas saved:',len(doc['frames']),'screens')

