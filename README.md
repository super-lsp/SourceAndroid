# 求生之路 2 安卓社区增强版

**0.1.9-community.8-test** · 简体中文启动器 · Steam 下载自动选线 · 陀螺仪瞄准 · 模组管理 · 联机合作

基于 [tinsarfal/SourceAndroid 0.1.9](https://github.com/tinsarfal/SourceAndroid/releases/tag/0.1.9) 的社区测试版。两个架构功能相同，选一个安装即可。请自备游戏文件，或通过 Steam 下载已拥有的游戏。

## 下载当前版本

| 设备 | 安装包 | 验证情况 |
| --- | --- | --- |
| 多数安卓手机 | **[下载 ARM64 APK](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-community.8-test/Left4Dead2Android-0.1.9-community.8-test-arm64-v8a.apk)** | OnePlus Android 16 实测安装、选图和开房 |
| 需要 32 位应用的旧设备 | [下载 ARMv7 APK](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-community.8-test/Left4Dead2Android-0.1.9-community.8-test-armeabi-v7a.apk) | 已核对签名、对齐和包内容，真机待测 |

[发布页](https://github.com/super-lsp/SourceAndroid/releases/latest) · [SHA-256 校验值](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-community.8-test/SHA256SUMS.txt) · [本版补丁源码 ZIP](https://github.com/super-lsp/SourceAndroid/archive/refs/tags/v0.1.9-community.8-test.zip) · [验证记录](docs/changes/修改记录.md)

**安装前先备份存档和设置，暂停下载并退出游戏。** 同签名、同架构的社区版可以覆盖安装。原作者版本的签名不同，直接覆盖会失败，遇到冲突请先保留原安装和数据。启动器内的更新检查仍指向上游，请从本仓库的 Releases 获取社区更新。

桌面名称为「求生之路2」，陀螺仪仍在「设置与工具」。打开 **模组管理 → 模组分类** 即可确认已是增强版。GitHub 自动生成的 Source code 压缩包用于查看和构建补丁，手机安装请选上方 APK。

## 联机合作

启动器只保留「快速战役」旁的「联机合作」入口。

- 同一 Wi-Fi 或热点下可直接使用本地地址。异地玩家先用组网软件加入同一个虚拟局域网。
- 房主进入「联机合作 → 创建房间」，核对地址。多张网卡可点「切换」。选好地图，复制或分享邀请，再点「开始游戏」。
- 等房主进图后，队友进入「联机合作 → 加入房间」，粘贴邀请或填写房主 IP、主机名和可选端口，核对后点「加入游戏」。再次加入可点最近房间。
- 开房前可选择官方战役或已启用的附加地图。详见[联机说明](docs/modules/SA-005-异地联机.md)。
- 按键使用原版编辑器。进图后点左上角齿轮，再点左下角「Icons / layout」，在「按键布局」里点「＋ 添加按键」。选中某个按键后向下滚动右侧面板可调不透明度、颜色与亮度。

## 功能入口

| 功能 | 在哪里使用 |
| --- | --- |
| [简体中文](docs/modules/SA-001-启动器汉化.md) | 启动器界面已汉化。游戏字幕在「设置与工具 → 显示与控制 → 游戏语言」选择简体中文，保存后重启。语音由游戏文件决定。 |
| [Steam 自动选线](docs/modules/SA-002-Steam自动选线.md) | 「从 Steam 下载」传输游戏或工坊数据块时比较可用节点。网页直链、校验和解压不参与选线，实际提速取决于网络。 |
| [陀螺仪瞄准](docs/modules/SA-003-陀螺仪瞄准.md) | 「设置与工具 → 陀螺仪瞄准」默认关闭。可选全局或按住开镜键，先静置校准、试瞄再保存。全局模式已实测，触控开镜联动待进一步验证。 |
| [模组分类](docs/modules/SA-004-模组分类.md) | 「模组管理 → 模组分类」新建多级分类、搜索、多选归类、按组启停或导入已有分类。父分类包含下级。 |

### 如何整理模组

1. 把 VPK 放入游戏数据的 `left4dead2/addons/`，或在启动器里导入。打开 **模组管理 → 模组分类**。本地附加内容默认折叠，可以展开查看原版缩略图和单包开关。
2. 新建分类，点按进入子分类。长按分类或模组进入多选，整行可点。选中模组后可点「归类」。点按单个模组可以查看详情、设置显示名和备注，不改文件名。详情里可查看本机添加和更新时间，长按分类可看创建时间。旧记录无法追溯时显示「未知」。
3. 退出游戏后长按分类，可整组启停、重命名、更改上级或删除。整组包含下级。启停会在 `addons/` 和 `addons_disabled/` 间移动文件并同步清单。操作期间不要强行关闭应用。
4. 「冲突检查」列出已启用 VPK 的同路径冲突。点模组查看具体路径和关联项，选择「定位」「禁用」或「删除」。禁用后本次报告仍可重新启用。启用前发现冲突时，可点「处理冲突」取消本次启用并打开报告。同名地图和多个版本请分开启用。
5. 长按后点底栏「删除」。选模组只处理勾选项，选分类时还可选「只删除分类」保留文件。「移入回收站」可从 **更多 → 回收站** 恢复。**彻底删除** 和回收站内的 **永久删除** 均无法撤销，确认前请核对清单。

已有分类可按[导入格式](docs/modules/SA-004-模组分类.md#导入已有分类)准备 `left4dead2/mod-folders.tsv`。社区包不附带个人分类表、第三方模组或完整游戏本体。

## 补丁源码

`main` 包含[中文词表](zh-CN.json)、[选线](route/)、[陀螺仪](gyro/)、[模组管理](mods/)、[联机合作](lan/)、构建脚本和测试。完整引擎源码未随上游发行包提供。社区安装包单独签名，与上游版本分开发行。

## 在 Windows 上打包

准备 Python 3.10 或更新版本、JDK 21、Android SDK Build Tools 35.0.0 和同一 SDK 下的 Android 34 平台。在仓库外新建输入目录，把 [两个上游 APK](https://github.com/tinsarfal/SourceAndroid/releases/tag/0.1.9) 和 [Apktool 3.0.3](https://github.com/iBotPeaches/Apktool/releases/tag/v3.0.3) 放进去。

| 输入文件 | SHA-256 |
| --- | --- |
| Left4Dead2Android-0.1.9.apk | `ea52a0b2dffc032170d380110b1eb2bd8d348a8c7269954515185421c9972fbf` |
| Left4Dead2Android-0.1.9-armv7.apk | `5041919e1a1d57c9fedce0feb5037f25011845aae6ee2d310575dc9b85a494fc` |
| apktool_3.0.3.jar | `dbf930b076c6b9be08d57c449cacefc3bdd6b71ebd59b3066fc0e1f5b14f9423` |

在仓库根目录打开 PowerShell，按本机位置调整前两行。首次运行时创建独立密钥。使用相同的密钥库和密钥密码，在终端提示时输入。输出目录中如有同名 APK，脚本会停止，请换用新目录。

```powershell
$inputs = "C:\workspace\SA-build"
$tools = "C:\AndroidSdk\build-tools\35.0.0"
$ks = Join-Path $inputs "sourceandroid-zh.p12"
if (-not (Test-Path -LiteralPath $ks)) {
    keytool -genkeypair -keystore $ks -storetype PKCS12 -alias sourceandroid-zh -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=SourceAndroid zh-CN community build"
    if ($LASTEXITCODE -ne 0) { throw "创建密钥失败" }
}
python -B build_both.py --inputs $inputs --build-tools $tools --ks $ks --out "$inputs\mods-dist"
```

本地构建的输出文件为 `Left4Dead2Android-0.1.9-community.8-test-arm64-v8a.apk` 和 `Left4Dead2Android-0.1.9-community.8-test-armeabi-v7a.apk`。如只需一种架构，可用 `python -B build.py --help` 查看参数。单独运行时须通过本地环境变量 `SA_KS_PASS` 提供密钥库密码。不要将密钥、密码、原包或构建产物提交至仓库。

## 如何核验

- `python -B -m unittest -v test_build test_route test_gyro test_mods test_lan` 检查替换范围、受保护的字面量、条件判断、格式占位符、资源表、归档完整性、分类、批量启停、联机邀请、开房选图及启动器入口。
- 双架构脚本核对输入哈希、APK 签名、16 KiB ZIP 对齐及文件内容。主 DEX 增加下载回调、陀螺仪、模组分类和联机合作入口，`classes7.dex` 包含选线与统计逻辑，`classes8.dex` 包含陀螺仪设置、输入、模组分类和联机合作逻辑。清单、游戏引擎、原有的第二至第六个 DEX、图标和其他运行资源沿用原包。
- `python -B verify_zh.py 原版.apk 汉化版.apk` 可单独回读译文、架构和其余文件。静态校验不涵盖 Steam 登录、游戏运行或联机。

在仓库根目录运行下列 PowerShell 命令测试选线。最后一项使用回环地址的 HTTP 服务，测试不使用 Steam 账户。

```powershell
$classes = Join-Path $env:TEMP ("sa-route-" + [guid]::NewGuid())
$src = (Get-ChildItem -LiteralPath .\route -File -Filter *.java).FullName
javac -encoding UTF-8 --release 8 -Xlint:-options -d $classes $src
if ($LASTEXITCODE) { throw "编译失败" }
foreach ($test in 'RoutePolicyTest','RouteStatsTest','RouteBridgeTest','RouteLoopbackTest') {
    java -ea -cp $classes "com.sourceandroid.route.$test"
    if ($LASTEXITCODE) { throw $test }
}
```

## 维护词表

`zh-CN.json` 中的 `dex` 按完整字符串匹配，`overrides` 按类区分相同原文的不同用途，`resources` 按 Android 资源名匹配。修改时保留格式符、换行和有拼接用途的空格。例子包括触控按键的“换弹”和工坊浏览器里的“重新加载”，两者原文均为 `Reload`。

仅支持上表列出的原包。适配新版时需要重新核对资源索引、文案引用、配置字段和状态判断。请勿仅替换 SHA-256 后直接发布。

[上游发布页](https://github.com/tinsarfal/SourceAndroid/releases) · [上游 Discord](https://discord.gg/MyEy5PefaN)
