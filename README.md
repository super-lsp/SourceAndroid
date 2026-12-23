# 求生之路 2 安卓启动器 · 陀螺仪测试版

这个社区测试版包含简体中文启动器、Steam 下载自动选线和手机陀螺仪瞄准，适用于 SourceAndroid 0.1.9。

**[下载 ARM64 安装包（多数手机）](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-zh-CN-gyro.1/Left4Dead2Android-0.1.9-zh-CN-route-gyro-arm64-v8a.apk)**　·　[下载 ARMv7 安装包（32 位）](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-zh-CN-gyro.1/Left4Dead2Android-0.1.9-zh-CN-route-gyro-armeabi-v7a.apk)

[发布页与校验文件](https://github.com/super-lsp/SourceAndroid/releases/tag/v0.1.9-zh-CN-gyro.1)　·　[陀螺仪源码与英文接入说明](gyro/)　·　[完整测试分支](https://github.com/super-lsp/SourceAndroid/tree/test/gyro)　·　[相对选线版的源码补丁](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-zh-CN-gyro.1/SourceAndroid-0.1.9-gyro.patch)

在启动器首页下滑到 **设置与工具 → 陀螺仪瞄准**，选「全局」或「按住开镜键」，静置校准并保存后进游戏。默认关闭。「按住开镜键」根据触控按键判断，松手即停。桌面名称为「求生之路 2 · 陀螺仪」。

全局模式已在 OnePlus 手机（Android 16、ARM64）实战确认视角跟随与方向。按住开镜键模式与 ARMv7 真机待测。详细步骤见 [SA-003](docs/modules/SA-003-陀螺仪瞄准.md)。

同架构、同签名的社区汉化版或选线版可覆盖升级，安装前请备份并暂停下载。原作者签名与社区签名不同。APK 不含游戏数据，请使用自己的游戏文件。

## 之前发布的版本（均不含陀螺仪）

普通安装请选纯汉化版。想试用 Steam 自动选线时，请选测试版。每台设备只需安装一个对应架构的 APK。

| 版本 | ARM64（64 位） | ARMv7（32 位） |
| --- | --- | --- |
| [纯汉化版](https://github.com/super-lsp/SourceAndroid/releases/tag/v0.1.9-zh-CN) | [下载 APK](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-zh-CN/Left4Dead2Android-0.1.9-zh-CN-arm64-v8a.apk) | [下载 APK](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-zh-CN/Left4Dead2Android-0.1.9-zh-CN-armeabi-v7a.apk) |
| [自动选线测试版](https://github.com/super-lsp/SourceAndroid/releases/tag/v0.1.9-zh-CN-route.1) | [下载 APK](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-zh-CN-route.1/Left4Dead2Android-0.1.9-zh-CN-route-arm64-v8a.apk) | [下载 APK](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-zh-CN-route.1/Left4Dead2Android-0.1.9-zh-CN-route-armeabi-v7a.apk) |

两版使用相同的社区签名，切换前请暂停下载、备份存档与设置并保持架构一致。每个版本的发布页都提供 `SHA256SUMS.txt`。自动选线已通过模拟测试，手机直连 Steam 的效果待实测。

[纯汉化补丁源码](https://github.com/super-lsp/SourceAndroid/tree/zh-CN) · [选线补丁源码](https://github.com/super-lsp/SourceAndroid/tree/test/cdn-route) · [Java 选线逻辑](https://github.com/super-lsp/SourceAndroid/tree/test/cdn-route/route)

上游发行仓库没有提供完整安卓工程。这里公开的是应用于 0.1.9 发行包的补丁源码、译文、构建脚本和测试。

适配 [tinsarfal/SourceAndroid 0.1.9](https://github.com/tinsarfal/SourceAndroid/releases/tag/0.1.9) 的 ARM64 和 ARMv7 版本。本分支提供社区译文、打包脚本和校验工具。游戏数据需自行提供，或在启动器中通过 Steam 下载已拥有的游戏。

**安装前请备份存档和设置。** 汉化包沿用原包名，使用独立签名，不能直接覆盖原版。启动器的检查更新功能仍指向上游，原版 APK 也不能直接覆盖汉化版。请妥善保管本地签名密钥和密码，以后升级需要复用同一密钥。

## 选线测试版

分支 `test/cdn-route` 在[纯汉化分支](https://github.com/super-lsp/SourceAndroid/tree/zh-CN)基础上增加 Steam 分块自动选线。桌面应用名为“求生之路 2 · 选线测试”。从启动器进入“从 Steam 下载”，传输游戏或工坊的 Steam 数据块时自动比较候选节点。直接下载网页文件、获取清单和校验本地文件不参与选线。

同一包名无法同时安装两个版本。先暂停任务并备份存档和设置。如果已经安装用相同密钥签名的纯汉化版，选择相同架构的测试包覆盖安装。需要回退时用同签名、同架构的纯汉化包覆盖。遇到签名冲突请先保留原安装及备份。

测速时请在同一网络下对比两个版本，保持代理状态一致，避开登录、校验和解压阶段。每次记录连续传输至少 60 秒的平均速度、近期节点与停顿情况。节点名只表示最近处理数据的主机，速度是全部并发任务已收到的压缩数据量估算值。剩余时间按解压后的数据进度估算，样本不足时隐藏。只有一个可用节点、所有线路都慢或瓶颈在本地时，自动选线可能没有收益。更多细节见 [SA-002](docs/modules/SA-002-Steam自动选线.md)。

## 汉化范围

启动器主界面、战役与章节选择、局域网合作、触控布局、文件导入、备份、Steam 下载、创意工坊、模组管理和更新提示。网页、第三方模组标题和远端发布说明沿用来源语言。

游戏内的文字和字幕由游戏文件决定。进入 **设置与工具 → 显示与控制 → 游戏语言 → 简体中文**，保存后重新启动游戏。如果启动参数包含 `-language`，该参数优先生效。语音取决于游戏支持的语音包。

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
python -B build_both.py --inputs $inputs --build-tools $tools --ks $ks --out "$inputs\gyro-dist"
```

输出文件为 `Left4Dead2Android-0.1.9-zh-CN-route-gyro-arm64-v8a.apk` 和 `Left4Dead2Android-0.1.9-zh-CN-route-gyro-armeabi-v7a.apk`。如只需一种架构，可用 `python -B build.py --help` 查看参数。单独运行时须通过本地环境变量 `SA_KS_PASS` 提供密钥库密码。不要将密钥、密码、原包或构建产物提交至仓库。

## 如何核验

- `python -B -m unittest -v test_build test_route test_gyro` 检查替换范围、受保护的字面量、条件判断、格式占位符、资源表和归档完整性。
- 双架构脚本核对输入哈希、APK 签名、16 KiB ZIP 对齐及文件内容。主 DEX 增加下载回调和陀螺仪入口，`classes7.dex` 包含选线与统计逻辑，`classes8.dex` 包含陀螺仪设置和输入逻辑。清单、游戏引擎、原有的第二至第六个 DEX、图标和其他运行资源沿用原包。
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
