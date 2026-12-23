# 求生之路 2 安卓启动器 · 简体中文补丁

## 下载启动器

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

## 汉化范围

启动器主界面、战役与章节选择、局域网合作、触控布局、文件导入、备份、Steam 下载、创意工坊、模组管理和更新提示。网页、第三方模组标题和远端发布说明沿用来源语言。

游戏内的文字和字幕由游戏文件决定。进入 **设置与工具 → 显示与控制 → 游戏语言 → 简体中文**，保存后重新启动游戏。如果启动参数包含 `-language`，该参数优先生效。语音取决于游戏支持的语音包。

## 在 Windows 上打包

准备 Python 3.10 或更新版本、JDK 21 和 Android SDK Build Tools 35.0.0。在仓库外新建输入目录，把 [两个上游 APK](https://github.com/tinsarfal/SourceAndroid/releases/tag/0.1.9) 和 [Apktool 3.0.3](https://github.com/iBotPeaches/Apktool/releases/tag/v3.0.3) 放进去。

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
python -B build_both.py --inputs $inputs --build-tools $tools --ks $ks --out "$inputs\dist"
```

如只需一种架构，可用 `python -B build.py --help` 查看参数。单独运行时须通过本地环境变量 `SA_KS_PASS` 提供密钥库密码。不要将密钥、密码、原包或构建产物提交至仓库。

## 如何核验

- `python -B -m unittest -v test_build` 检查替换范围、受保护的字面量、条件判断、格式占位符、资源表和归档完整性。
- 双架构脚本核对输入哈希、APK 签名、16 KiB ZIP 对齐及文件内容。除主 DEX、资源字符串池和签名外，清单、游戏引擎、其他 DEX、图标和运行资源沿用原包。
- `python -B verify_zh.py 原版.apk 汉化版.apk` 可单独回读译文、架构和其余文件。静态校验不涵盖 Steam 登录、游戏运行或联机。

## 维护词表

`zh-CN.json` 中的 `dex` 按完整字符串匹配，`overrides` 按类区分相同原文的不同用途，`resources` 按 Android 资源名匹配。修改时保留格式符、换行和有拼接用途的空格。例子包括触控按键的“换弹”和工坊浏览器里的“重新加载”，两者原文均为 `Reload`。

仅支持上表列出的原包。适配新版时需要重新核对资源索引、文案引用、配置字段和状态判断。请勿仅替换 SHA-256 后直接发布。

[上游发布页](https://github.com/tinsarfal/SourceAndroid/releases) · [上游 Discord](https://discord.gg/MyEy5PefaN)
