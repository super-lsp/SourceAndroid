# 求生之路 2 安卓社区增强版

简体中文启动器 · Steam 下载自动选线 · 陀螺仪瞄准 · 多级模组分类

基于 [tinsarfal/SourceAndroid 0.1.9](https://github.com/tinsarfal/SourceAndroid/releases/tag/0.1.9) 的社区补丁。两个架构都包含以上四项功能，选一个 APK 安装即可。需自备游戏文件，或在启动器中通过 Steam 下载已拥有的游戏。

## 下载安装包

| 设备 | 社区版 0.1.9 · 第 1 版 | 验证情况 |
| --- | --- | --- |
| 多数安卓手机，含 OnePlus | **[下载 ARM64 APK](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-community.1/Left4Dead2Android-0.1.9-community.1-arm64-v8a.apk)** | Android 16 真机进图，实测模组管理 |
| 需要 32 位应用的旧设备 | [下载 ARMv7 APK](https://github.com/super-lsp/SourceAndroid/releases/download/v0.1.9-community.1/Left4Dead2Android-0.1.9-community.1-armeabi-v7a.apk) | 签名、对齐、包内容已核对，真机待测 |

[本版说明和 SHA-256 校验值](https://github.com/super-lsp/SourceAndroid/releases/tag/v0.1.9-community.1) · [所有历史版本](https://github.com/super-lsp/SourceAndroid/releases) · [更新记录](docs/changes/修改记录.md)

**安装前先备份存档和设置，暂停下载并退出游戏。** 同签名、同架构的社区版可以覆盖安装。原作者版本的签名不同，直接覆盖会失败，遇到冲突请先保留原安装和数据。启动器内的更新检查仍指向上游，请从本仓库的 Releases 获取社区更新。

本版沿用桌面名称「求生之路 2 · 陀螺仪」。打开 **模组管理 → 模组分类** 即可确认已是增强版。GitHub 自动生成的 Source code 压缩包用于查看和构建补丁，手机安装请选上方 APK。

## 功能入口

| 功能 | 在哪里使用 |
| --- | --- |
| [简体中文](docs/modules/SA-001-启动器汉化.md) | 启动器界面已汉化。游戏字幕在「设置与工具 → 显示与控制 → 游戏语言」选择简体中文，保存后重启。语音由游戏文件决定。 |
| [Steam 自动选线](docs/modules/SA-002-Steam自动选线.md) | 「从 Steam 下载」传输游戏或工坊数据块时比较可用节点。网页直链、校验和解压不参与选线，实际提速取决于网络。 |
| [陀螺仪瞄准](docs/modules/SA-003-陀螺仪瞄准.md) | 「设置与工具 → 陀螺仪瞄准」默认关闭。可选全局或按住开镜键，先静置校准、试瞄再保存。全局模式已实测，触控开镜联动待进一步验证。 |
| [模组分类](docs/modules/SA-004-模组分类.md) | 「模组管理 → 模组分类」新建多级分类、搜索、多选归类、按组启停或导入已有分类。父分类包含下级。 |

### 如何整理模组

1. 在游戏数据的 `left4dead2/addons/` 放入本地 VPK，或在启动器里导入。首次打开分类页，在「未分类」或「全部模组」中勾选文件。
2. 先建分类和子分类，例如「武器 → 近战武器 → 砍刀」。选中多个模组后点「归类」。整理分类只写索引，删除分类会保留模组。
3. 退出游戏后用「整组启用」或「整组禁用」，确认预览清单。启动器会在 `addons/` 和 `addons_disabled/` 之间移动对应文件并同步启用清单。操作期间不要强行关闭应用。地图的不同版本建议分开启用。

已有分类可按[导入格式](docs/modules/SA-004-模组分类.md#导入已有分类)准备 `left4dead2/mod-folders.tsv`。社区包不附带个人分类表、第三方模组或完整游戏本体。

## 界面预览

下图来自早期汉化版和选线版，供定位功能。增强版还提供陀螺仪设置和模组分类。

| 启动器首页 | 显示与控制 | Steam 下载 |
| :---: | :---: | :---: |
| <img src="docs/home.png" width="236" alt="中文启动器首页"> | <img src="docs/controls.png" width="236" alt="触控设置"> | <img src="docs/steam.png" width="236" alt="Steam 下载界面"> |

## 源码和历史版本

`main` 是唯一维护分支，包含社区补丁源码、中文词表、构建脚本和测试。完整引擎源码未随上游发行包提供。上游项目见 [tinsarfal/SourceAndroid](https://github.com/tinsarfal/SourceAndroid)，原作者社区见 [Discord](https://discord.gg/MyEy5PefaN)。

| 历史版本 | 安装包 | 对应源码 |
| --- | --- | --- |
| 纯汉化 | [下载](https://github.com/super-lsp/SourceAndroid/releases/tag/v0.1.9-zh-CN) | [查看](https://github.com/super-lsp/SourceAndroid/tree/v0.1.9-zh-CN) |
| 自动选线测试版 | [下载](https://github.com/super-lsp/SourceAndroid/releases/tag/v0.1.9-zh-CN-route.1) | [查看](https://github.com/super-lsp/SourceAndroid/tree/v0.1.9-zh-CN-route.1) |
| 陀螺仪测试版 | [下载](https://github.com/super-lsp/SourceAndroid/releases/tag/v0.1.9-zh-CN-gyro.1) | [查看](https://github.com/super-lsp/SourceAndroid/tree/v0.1.9-zh-CN-gyro.1) |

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

本地构建的输出文件为 `Left4Dead2Android-0.1.9-zh-CN-route-gyro-mods-arm64-v8a.apk` 和 `Left4Dead2Android-0.1.9-zh-CN-route-gyro-mods-armeabi-v7a.apk`。发布附件按社区版号重命名，文件内容不变。如只需一种架构，可用 `python -B build.py --help` 查看参数。单独运行时须通过本地环境变量 `SA_KS_PASS` 提供密钥库密码。不要将密钥、密码、原包或构建产物提交至仓库。

## 如何核验

- `python -B -m unittest -v test_build test_route test_gyro test_mods` 检查替换范围、受保护的字面量、条件判断、格式占位符、资源表、归档完整性、分类及批量启停。
- 双架构脚本核对输入哈希、APK 签名、16 KiB ZIP 对齐及文件内容。主 DEX 增加下载回调、陀螺仪和模组分类入口，`classes7.dex` 包含选线与统计逻辑，`classes8.dex` 包含陀螺仪设置、输入和模组分类逻辑。清单、游戏引擎、原有的第二至第六个 DEX、图标和其他运行资源沿用原包。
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
