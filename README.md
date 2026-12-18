# Roxy 1.1 · 链接收藏家（LinkSaver）— Android + iOS

一个纯本地运行的 Android / iOS 应用：粘贴**微信公众号文章 / 小红书 / 抖音**的分享链接或整段分享文案，自动识别平台、解析图片和视频，选择后下载到系统相册/媒体库。不需要后端服务器，不需要登录账号。

当前版本 **Roxy 1.1**：Android 侧为 versionCode 3；iOS 侧为 build 3（bundle id `com.roxy.linksaver`）。在 1.0.0 的基础上增加了历史记录、保存位置自定义、跟随系统/浅色/深色外观、圆角与动效优化、Roxy 署名与 MIT 开源提示，以及 **iOS 原生版本（SwiftUI + GitHub Actions 线上编译未签名 IPA）**。

## 交付物

| 内容 | 路径 |
| --- | --- |
| 完整 Android 工程 | `link-saver/LinkSaver/` |
| 完整 iOS 工程（SwiftUI 源码 + XcodeGen 描述） | `link-saver/ios/`（工程说明见 `link-saver/ios/README.md`） |
| iOS 未签名 IPA 的 GitHub Actions 工作流 | `link-saver/.github/workflows/ios-unsigned.yml` |
| iOS 未签名 IPA（GitHub Actions 构建产物，需自签） | `link-saver/dist/LinkSaver-1.1-unsigned.ipa` |
| 可直接安装的 APK（debug 签名） | `link-saver/dist/Roxy-1.1-debug.apk` |
| Gradle 原始产物 | `link-saver/LinkSaver/app/build/outputs/apk/debug/app-debug.apk` |
| 一键上传 GitHub 脚本（PowerShell） | `link-saver/upload-to-github.ps1` |
| 一键上传 GitHub 启动器（双击） | `link-saver/一键上传GitHub.cmd` |
| 开源许可证 | `link-saver/LICENSE`（MIT） |
| 构建说明 | `link-saver/README.md`（本文件） |

- 包名：`com.linksaver.app`；桌面应用名：链接收藏家；版本名：`Roxy 1.1`（versionCode 3）
- 最低 Android 版本：**Android 8.0（API 26）**；compileSdk / targetSdk = 34
- APK 大小：16,919,619 字节
- APK SHA-256：`BE1AD59E0066715F34B3667C165C1CF7C96DDC9B9734F5AAD6CB642208CF13E5`
- 签名：Android Debug（APK Signature Scheme v2，`CN=Android Debug, O=Android, C=US`）
- 安装：`adb install -r link-saver/dist/Roxy-1.1-debug.apk`，或把 APK 发到手机后手动允许“安装未知来源应用”。
- iOS：最低 **iOS 16.0**；已由 GitHub Actions 的 macOS 运行器编译出未签名 IPA，随源码包提供于 `link-saver/dist/LinkSaver-1.1-unsigned.ipa`（1,096,869 字节，SHA-256 `e1afd4608b3e9897f2da380e4887f3cf0486c54687fd326f8159c33f79f39263`），也可在仓库 **Actions → iOS Unsigned Build** 的成功运行中下载 artifact `LinkSaver-1.1-unsigned-ipa`；用你自己的证书/工具自签后安装。

## Roxy 1.1 更新内容

- **历史记录**：新增底部「历史」标签页，分「解析记录」和「下载记录」两组。自动保存最近 30 条解析结果（可重新打开结果、重新解析或删除）与最近 100 条成功下载记录（含文件名、类型、大小、保存位置、时间，支持删除）。删除历史不会删除已经保存到相册的文件。
- **保存位置自定义**：「设置 → 保存位置」可分别更改图片目录（默认 `Pictures/LinkSaver`）和视频目录（默认 `Movies/LinkSaver`），支持在主目录下输入最多 4 级子目录；修改前实时预览完整路径，可一键恢复默认。新设置立即应用于之后的新下载，已保存的文件不受影响。
- **外观与动效**：「设置 → 外观」支持 **跟随系统 / 浅色 / 深色**，立即生效并持久保存；切换时颜色平滑过渡，状态栏与导航栏同步适配，标签切换、勾选、进度条、结果弹层、保存位置编辑弹窗均有过渡动效。整体圆角更柔和（卡片 26dp、弹窗 28dp、分段控件胶囊形）。
- **署名与开源提示**：设置页「关于」新增「署名 Roxy」和「开源许可 MIT License」，新增「开源提示」卡片与「Designed & developed by Roxy · MIT License」页脚；桌面应用名仍为「链接收藏家」。
- **一键上传 GitHub**：新增 `upload-to-github.ps1` 与 `一键上传GitHub.cmd`，详见下文。
- **iOS 版本**：新增 `ios/` SwiftUI 工程（解析、下载、相册保存、历史、外观设置、圆角 HIG 界面），以及 `.github/workflows/ios-unsigned.yml`，在 GitHub 的 macOS 运行器上生成 Xcode 工程并打包未签名 IPA。

## iOS 版本（GitHub 线上编译 + 自签）

- **最低系统**：iOS 16.0；**bundle id**：`com.roxy.linksaver`；**版本**：1.1（build 3）；支持 iPhone 与 iPad（界面主要按 iPhone 设计）。
- **实现**：SwiftUI 原生界面 + 从 Kotlin 版本 1:1 移植的 Swift 解析核心，不引入第三方依赖；保存到系统「照片」App，可在设置中自定义相簿名称（默认「链接收藏家」）。
- **构建方式**：本机为 Windows，没有 Xcode，因此不在本地编译；由 GitHub Actions 的 `macos-15-intel` 运行器安装 XcodeGen、生成 `.xcodeproj`，再用 `xcodebuild` 以 `CODE_SIGNING_ALLOWED=NO` 编译真机 Release 包，并打包成未签名 IPA。之所以选择 Intel 运行器，是因为新仓库的 arm64 `macos-15` 队列容易因容量不足而超时取消。
- **已完成的真实构建**：2026-12-18 在提交 `5eb273d` 上，工作流运行 [`50317151899`](https://github.com/jwy20041027-droid/LineService/actions/runs/50317151899) 成功（Xcode 16.4，所有步骤成功），生成 artifact `LinkSaver-1.1-unsigned-ipa`。此前两次失败的编译错误已修复并提交。
- **获取 IPA**：本次交付的 IPA 已下载并放在 `link-saver/dist/LinkSaver-1.1-unsigned.ipa`；以后也可在仓库 **Actions → iOS Unsigned Build** 的最新成功运行页面下载 artifact **`LinkSaver-1.1-unsigned-ipa`**（zip），解压得到 `LinkSaver-1.1-unsigned.ipa`。
- **安装**：该 IPA 未签名，需要用你自己的 Apple 开发者证书或自签工具（Sideloadly、AltStore 等）签名后安装；仓库不包含任何证书、描述文件或 Apple 账号信息。首次真机运行需在 iOS 设置中信任对应开发者证书。
- **详细说明、取舍与已知限制**：见 [`ios/README.md`](ios/README.md)。

## 功能与使用流程

1. 粘贴链接或整段分享文案（含短链、口令、表情和“复制本条信息…”等冗余文本）。支持从剪贴板一键粘贴。
2. 自动识别平台（微信公众号 / 小红书 / 抖音），显示已识别平台；也可以直接点击「解析」。
3. 应用跟随短链重定向、读取公开页面、提取媒体；解析结果以圆角结果弹层展示。
4. 结果列表包含缩略图、类型（图片/视频）、分辨率、时长、文件大小（平台提供时）、画质标签、标题/作者/警告信息。
5. 勾选需要的条目后下载：显示等待、进度（百分比或已下载字节）、成功或失败；失败项可单独重试或「重试失败项」。下载并发数为 2。
6. 下载成功的图片/视频通过 `MediaStore` 写入系统相册（iOS 写入系统「照片」App 的指定相簿）；解析记录与下载记录在「历史」中回看；保存位置、外观等在「设置」中调整。

### 保存位置与权限

- 图片默认保存到 `Pictures/LinkSaver/`，视频默认保存到 `Movies/LinkSaver/`；在设置中自定义子目录后，实际保存位置随之为 `Pictures/<自定义目录>/` 或 `Movies/<自定义目录>/`。设置的更改只影响之后的新下载，下载记录中会为每个文件保存实际位置。
- 子目录规则：首尾空白会被去除，`/` 与 `\` 统一为 `/`；最多 4 级；总长不超过 80 字符、单段不超过 40 字符；禁止 `.`、`..`、空段、以 `.` 开头或结尾、以及 `< > : " | ? *` 与控制字符；留空或输入非法时回退默认 `LinkSaver` 或保持原值（见 `SettingsStore.kt` 的 `normalizeStorageFolder`）。
- Android 10（API 29）及以上：通过 `MediaStore` 写入，**无需存储权限**。
- Android 8.0–9（API 26–28）：申请运行时 `WRITE_EXTERNAL_STORAGE`，写入公共目录后通过 `MediaScannerConnection` 通知媒体库。
- 历史记录与偏好设置保存在应用私有数据中（SharedPreferences）；清除应用数据会同时清除历史记录，但不会删除相册中已保存的文件。
- iOS 端受系统沙箱限制，不能自定义文件夹路径：「设置 → 保存位置」改为自定义**相册名称**，文件统一保存到「照片」App；首次保存需要授予相册访问权限。

### 界面设计说明（Apple HIG / Apple Design Resources / Icon Composer）

- 界面按 Apple Human Interface Guidelines 的清晰层级、一致性、留白与分组列表原则，用 Compose 基础组件自行实现，而不是套用 Material 3 控件：大标题、分组圆角卡片、细分隔线、底部 Tab Bar、iOS 风格圆角 Page Sheet、Alert 弹窗、44dp 以上点击区域、系统蓝强调色、浅色/深色双色板以及连续过渡动效。
- 字体使用 Android 系统无衬线字体（Roboto）并按 HIG 字号层级（Large Title 34、Title 22、Headline 17、Body 17、Callout 16、Subheadline 15、Footnote 13、Caption 12）排版。**没有打包 SF Pro**：它不允许随 Android 应用再分发，这是与原生 iOS 的主要差异。
- Apple Design Resources（<https://developer.apple.com/design/resources/>）提供的 UI Kit 是 Figma / Sketch / Photoshop 设计源文件，并非 Android 资源，无法直接导入 Gradle 工程；本项目把它们作为版式与控件规格参考，未复制其中的 Apple 图形资源。
- 图标参考 Icon Composer 的“分层、玻璃质感”思路（<https://developer.apple.com/icon-composer/>）：使用 Android 自适应图标的三层结构 `background / foreground / monochrome`，背景为蓝色渐变与高光，前景为叠加的半透明照片卡片和下载徽章（含描边、阴影与折射弧线示意），主体位于 66dp 安全区内；同时为 Android 13+ 提供单色主题图标，并提供深色资源变体。Icon Composer 本身仅支持 macOS 导出，本项目的矢量图标是手工按该风格绘制的近似实现，而不是 IC 文件转出的产物。
- 未使用 Apple 商标、App 图标模板中的专有图形或受版权保护的素材。
- iOS 版本直接使用 SwiftUI 原生控件、系统语义色、大标题与圆角卡片实现 HIG；iOS AppIcon 同样按分层玻璃风格用脚本生成，属于近似实现，不是 Icon Composer 的 `.icon` 文件。

## 工程结构

```
link-saver/
├── LinkSaver/                         # Android 工程
│   ├── app/src/main/java/com/linksaver/app/
│   │   ├── MainActivity.kt
│   │   ├── MainViewModel.kt           # 解析/选择/下载/历史/设置/外观状态
│   │   ├── core/                      # 纯 Kotlin 解析核心（可离线单测）
│   │   │   ├── Models.kt              # Platform / MediaType / MediaItem / ParsedMedia / LinkInfo
│   │   │   ├── LinkExtractor.kt       # 从分享文案提取并识别链接
│   │   │   ├── Http.kt                # HttpURLConnection 封装、手动跟随重定向、HTTPS 强制
│   │   │   ├── HtmlUtil.kt            # 实体/JS 转义/URL 归一化/内嵌 JSON 提取
│   │   │   ├── RequestHeaders.kt      # 各平台公开页面 UA / Referer
│   │   │   ├── WechatParser.kt        # 公众号文章解析
│   │   │   ├── XhsParser.kt           # 小红书解析
│   │   │   ├── DouyinParser.kt        # 抖音解析
│   │   │   ├── JsonExt.kt
│   │   │   └── ParserRepository.kt
│   │   ├── data/
│   │   │   ├── MediaDownloader.kt     # 下载、进度、备份 URL 重试、MediaStore/公共目录入库
│   │   │   ├── SettingsStore.kt       # 保存目录、ThemeMode 等偏好设置
│   │   │   └── HistoryStore.kt        # 解析历史与下载历史的本地持久化
│   │   ├── util/ThumbnailLoader.kt    # 自定义缩略图加载与内存缓存（无 Coil/Glide 依赖）
│   │   └── ui/
│   │       ├── LinkSaverApp.kt        # HIG 界面：解析 / 历史 / 设置
│   │       ├── theme/Theme.kt         # HIG 色板、字号与外观
│   │       └── components/HigComponents.kt # 圆角卡片、按钮、分段控件、弹窗、动效
│   ├── app/src/test/java/com/linksaver/app/
│   │   ├── core/OfflineParsersTest.kt # 16 个解析回归测试（合成 HTML/JSON）
│   │   ├── core/LiveParseTest.kt      # 7 个真实链接测试（需 LIVE_TESTS=1）
│   │   └── data/PersistenceTest.kt    # 11 个设置/历史持久化测试
│   ├── app/src/main/res/              # 主题、自适应图标（含 monochrome、深色变体）
│   ├── build.gradle.kts / settings.gradle.kts / gradle.properties / local.properties
│   └── gradlew / gradlew.bat / gradle/wrapper/
├── ios/                               # iOS 工程（SwiftUI + XcodeGen）
│   ├── project.yml                    # bundle id / 版本 / Info.plist / 权限描述
│   ├── README.md                      # iOS 构建、自签与限制说明
│   ├── tools/gen_icons.py             # AppIcon PNG 生成脚本
│   └── LinkSaver/
│       ├── App/LinkSaverApp.swift     # @main 入口
│       ├── Core/                      # Swift 版解析核心（Wechat/Xhs/Douyin/LinkExtractor/Http/HtmlUtil…）
│       ├── Data/                      # MediaDownloader / PhotoLibrarySaver / HistoryStore / SettingsStore / ThumbnailLoader
│       ├── ViewModels/AppViewModel.swift
│       ├── UI/                        # ParseView / HistoryView / SettingsView / RootView / Theme / Components
│       └── Resources/Assets.xcassets/ # AppIcon（18 张 PNG）与 AccentColor
├── .github/workflows/ios-unsigned.yml # GitHub Actions：生成 Xcode 工程并打包未签名 IPA
├── dist/Roxy-1.1-debug.apk            # 已复制并验证的最终 APK
├── upload-to-github.ps1               # 一键上传脚本
├── 一键上传GitHub.cmd                 # 双击启动器
├── LICENSE                            # MIT License（Copyright (c) 2026 Roxy）
├── README.md
├── .gitignore / .gitattributes
└── .tools/                            # 脚本下载的便携 Git/gh（被 .gitignore 忽略）
```

## 参考项目与移植取舍

> 对应说明也写在解析类的源码注释中。

| 参考项目 | 可复用的核心思路 | 在 Android 上的取舍与本地实现 |
| --- | --- | --- |
| [wechat-article-parser](https://github.com/huanjuedadehen/wechat-article-parser) | 公众号文章 HTML 解析：标题、公众号名、正文区域、正文图片 | 原项目是 Python 包，Android 不能直接运行，因此用 Kotlin 重写正文区域与元数据提取。原项目及参考实现不提取公众号原生视频地址；本项目额外解析页面内嵌的 `mpvideo.qpic.cn` JS 数据，按 `10002 > 10102 > 10004 > 10104` 选择最高画质。视频号（`mp-common-videosnap`）和腾讯视频外链在公开网页无可用文件，只给出警告。 |
| [XHS-Downloader](https://github.com/JoeanAmier/XHS-Downloader) | 小红书笔记数据模型：`imageList`、视频 `video.media.stream`、CDN 备份地址、去水印 master URL | 原项目是 Python 异步程序，部分接口依赖签名、Cookie 或账号；本项目只请求公开分享页并解析 `window.__INITIAL_STATE__`（兼容新布局 `noteData.data.noteData` 与旧布局 `note.noteDetailMap`）。视频优先 H.264，取分辨率/体积最大的流，masterUrl 失败时回退 backupUrls。 |
| [douyin_parse](https://github.com/DLWangSan/douyin_parse) | 短链解析、分享页 SSR 数据提取、`playwm → play` 去水印、`bit_rate` 备份流、图文作品 `images[]` | 原项目是 Python 程序；本项目用本地 HTTP 客户端跟随短链重定向，解析 `window._ROUTER_DATA`，递归寻找含 `aweme_id + video/images` 的作品对象。不调用签名接口、不需要 Cookie；页面要求验证码或已失效时返回明确中文错误。 |

三个解析器都只发出普通 HTTPS GET 请求，没有任何服务器端组件；所有媒体地址统一规范化为 `https://`，应用禁用了明文流量。下载失败时按备用地址、然后主地址的备选列表依次重试。

## 为 Android 做的本地化取舍

- **解析**：三个参考项目均为 Python，不能直接在 Android 进程内运行，且各自依赖 Python 生态（如 BeautifulSoup / aiohttp / 签名逻辑）。本项目用 Kotlin 重写为纯本地解析器，不引入 WebView、Python 运行时或后端服务。
- **网络与页面解析**：使用 `HttpURLConnection` + 手动重定向 + `org.json`，不引入 OkHttp / Jsoup 以减小 APK；解析完全基于各平台公开 HTML 中的内嵌 JSON/JS 数据。
- **图片与视频入库**：Android 10+ 使用 `MediaStore` 分区存储，Android 8–9 使用公共目录 + 运行时权限 + `MediaScannerConnection`；不使用已废弃的 `Environment.getExternalStorageDirectory()` 写 Android 10+ 的相册目录。
- **缩略图**：`ThumbnailLoader` 使用 `BitmapFactory` 采样解码与 `LruCache`，不依赖第三方图片库。
- **界面**：不引入 Material 3 的标准控件作为主要视觉层；按 HIG 重新实现底部标签栏、分组卡片、分段控件、弹窗和动效，并自行维护浅色/深色双色板。

## 为 iOS 做的本地化取舍

- **解析**：三个参考项目仍是 Python，不能嵌入 iOS App；因此把 Android 版的 Kotlin 解析逻辑逐文件移植为 Swift（`ios/LinkSaver/Core/`），同样只使用 `URLSession`、`JSONSerialization` 与 `NSRegularExpression`，不依赖第三方包。
- **保存**：iOS 不允许 App 写任意文件夹，因此不做目录选择；改为写入系统相册，并把“保存位置”定义为相簿名称。相册写入使用 `PHPhotoLibrary`（`readWrite` 权限），保存时若遇到 WebP 会先转成 JPEG。
- **工程**：使用 XcodeGen 的 `project.yml` 描述工程，避免在仓库中维护易冲突的 `.xcodeproj`；Xcode 工程由 CI 生成。
- **界面**：使用原生 SwiftUI 的 `TabView`、`NavigationStack`、分组卡片、圆角按钮、分段控件、`alert` 与系统动效，天然支持动态字体、浅色/深色模式与系统颜色。
- **测试与验证**：Windows 本机无 Swift/Xcode 工具链，未做本地编译与 XCTest；全部 Swift 文件通过 tree-sitter 语法解析与人工静态复核，并已由 GitHub Actions 在 macOS 上完成真实编译（运行 `50317151899` 成功，产物见上）。未在真实 iPhone 上做安装、解析与相册写入回归。详见 `ios/README.md`。

## 构建说明

### 环境要求

- JDK 17（当前环境：`jt/jdk`，OpenJDK 17.0.20.1）
- Android SDK Platform 34 + Build-Tools 34.0.0（`local.properties` 中的 `sdk.dir` 指向 SDK 根目录）
- Gradle 8.10.2（仓库已带 Wrapper，无需系统安装 Gradle）
- Android Gradle Plugin 8.7.3、Kotlin 2.0.21、Compose BOM 2024.09.03

### 通用构建命令

```powershell
cd link-saver\LinkSaver
# 确保 local.properties 的 sdk.dir、JAVA_HOME(JDK 17) 已配置
.\gradlew.bat :app:assembleDebug
# 可选：运行离线单元测试
.\gradlew.bat :app:testDebugUnitTest
```

生成的 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`；复制到发布目录：

```powershell
Copy-Item -Force .\app\build\outputs\apk\debug\app-debug.apk ..\dist\Roxy-1.1-debug.apk
```

### 本次实际使用的命令（Windows PowerShell）

当前机器的主目录下 `.gradle` / `.android` / `%TEMP%` 不可写，所以把 Gradle 用户目录、Android 用户目录和临时目录都重定向到了工程旁边的可写目录。若在正常开发机上构建，只保留 `JAVA_HOME` 和 SDK 配置即可。

```powershell
$ws = "C:\Users\93170\Documents\deepseek-harness\default-workspace"
$tmp = "$ws\link-saver\.tmp"
New-Item -ItemType Directory -Force $tmp | Out-Null

$env:TEMP = $tmp
$env:TMP = $tmp
$env:JAVA_HOME = "$ws\jt\jdk"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:GRADLE_USER_HOME = "$ws\link-saver\.gradle-home"
$env:ANDROID_USER_HOME = "$ws\link-saver\.android-home"
$env:JAVA_TOOL_OPTIONS = "-Djava.io.tmpdir=$tmp"
Remove-Item Env:LIVE_TESTS -ErrorAction SilentlyContinue

Set-Location "$ws\link-saver\LinkSaver"
.\gradlew.bat --no-daemon --console=plain :app:assembleDebug :app:testDebugUnitTest
```

- 本机 `local.properties`：`sdk.dir=C:/Users/93170/Documents/deepseek-harness/default-workspace/jt/asdk`
- 本次成功输出：`BUILD SUCCESSFUL in 47s`，APK 已复制为 `link-saver/dist/Roxy-1.1-debug.apk`。
- 签名验证：`apksigner verify --verbose --print-certs` 通过（v2 签名有效，单签名者 `CN=Android Debug`）。

> 说明：本机 SDK 只安装了 android-34 / android-37.x 平台，未安装 android-35，因此依赖使用与 compileSdk 34 兼容的版本（core-ktx 1.13.1、activity-compose 1.9.2、lifecycle 2.8.4、Compose BOM 2024.09.03），未升级到要求 compileSdk 35 的版本。

### iOS 构建（GitHub Actions，不在本机编译）

iOS 工程不在本机编译；本次已由 GitHub Actions 在 macOS 上编译成功，未签名 IPA 位于 `link-saver/dist/LinkSaver-1.1-unsigned.ipa`。正式构建流程为：

1. 推送仓库到 GitHub（`upload-to-github.ps1` / GitHub Desktop / `git push` 均可）。
2. 在仓库 **Actions → iOS Unsigned Build → Run workflow** 手动触发，或修改 `ios/**` 后由 push 自动触发。
3. 工作流运行在 `macos-15-intel` 上，执行 `brew install xcodegen` → `xcodegen generate` → `xcodebuild ... CODE_SIGNING_ALLOWED=NO build` → 打包 `Payload/LinkSaver.app` 为 IPA。
4. 在运行页面下载 artifact **`LinkSaver-1.1-unsigned-ipa`**；这是未签名 IPA，需要自签后安装。如果构建失败，可下载附加的 `xcodebuild-log` artifact 查看日志。

本次交付时，提交 `5eb273d` 的运行 [`50317151899`](https://github.com/jwy20041027-droid/LineService/actions/runs/50317151899) 已成功；首次编译（`50314203667`）暴露的两个 Swift 编译错误（`DouyinParser` 的 `throws`/`try` 与 `XhsParser` 的可选绑定）已修复，相关修复均已推送到 `main`。

更详细步骤、自签说明与 iOS 已知限制见 [`ios/README.md`](ios/README.md)。

## 一键上传 GitHub

### 使用方式

1. 先在浏览器登录要上传的 GitHub 账号。
2. 双击 `link-saver\一键上传GitHub.cmd`，或在 `link-saver` 目录下执行：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\upload-to-github.ps1
```

3. 脚本会：检测系统 Git / GitHub CLI（没有则下载便携版到 `.tools/`，不写入系统）→ 若未登录则启动 `gh auth login --web` 浏览器设备授权（按终端提示在浏览器输入一次性代码）→ 初始化仓库并提交本目录 → 创建 GitHub 仓库并推送。
4. 默认创建**公开**仓库 `Roxy-LinkSaver` 并推送 `main`；如果同名仓库已存在则直接推送更新。成功后打印仓库地址（默认自动打开浏览器，可用 `-NoOpen` 关闭）。

### 可选参数

```powershell
# 自定义仓库名 / 私有仓库 / 提交说明 / 仓库描述 / 不自动打开浏览器
powershell -NoProfile -ExecutionPolicy Bypass -File .\upload-to-github.ps1 `
  -RepoName "My-LinkSaver" -Visibility private -CommitMessage "Release Roxy 1.1" -NoOpen

# 只做本地准备（下载工具、初始化并提交），不登录、不访问 GitHub、不上传
powershell -NoProfile -ExecutionPolicy Bypass -File .\upload-to-github.ps1 -PrepareOnly
```

- 脚本上传的内容遵循 `.gitignore`：包含 Android 与 iOS 源码、`ios/project.yml`、`.github/workflows/ios-unsigned.yml`、README、LICENSE、`dist/Roxy-1.1-debug.apk`、`dist/LinkSaver-1.1-unsigned.ipa`（特例放行，便于直接下载）和构建脚本；**不包含** `.tools/`、`.tmp/`、`.gradle-home/`、`.android-home/`、`recon/`、`refs/`、`LinkSaver/local.properties`、生成的 Xcode 工程/构建产物/签名文件。推送到 `main`/`master` 时 iOS 工作流会自动开始一次未签名构建。
- 登录凭据由 GitHub CLI 保存在系统凭据管理器中，不会写入仓库；脚本也不会把账号密码写入任何文件。
- 要求 Windows PowerShell 5.1+、可访问 GitHub（脚本会尝试下载便携 Git/gh；受限网络可能需要在系统预先安装 Git 与 `gh`）。首次运行需下载约 40–70 MB 的便携工具，耗时取决于网络。
- 若仓库已存在且本地已有 `origin`，脚本会更新提交并推送；推送冲突（远端有新提交）时按 Git 的普通错误提示处理，需手动拉取后重试。
- 本次已用 `-PrepareOnly` 在本机验证：下载便携 Git、初始化仓库、提交 100 个受控文件（含 iOS 源码、`ios/project.yml`、`ios/README.md` 与 `.github/workflows/ios-unsigned.yml`），且 `.tools/`、`.tmp/`、缓存、`local.properties`、`recon/`、`refs/`、生成的 Xcode 工程与 IPA 均被忽略。交付时也用真实的 `jwy20041027-droid/LineService` 仓库完成了浏览器授权、创建远程仓库与推送，并成功触发 iOS 工作流；浏览器登录状态与 `gh` 令牌未写入仓库。

## 测试

### 离线单元测试（27 个，全部通过）

```powershell
# 与上述构建相同的环境变量
.\gradlew.bat --no-daemon --console=plain :app:testDebugUnitTest
```

- `OfflineParsersTest`（16 个）：链接提取（分享文案、Markdown 包裹、无协议短链、去重）、URL 归一化与 JS 反转义、微信公众号图文/视频画质选择、小红书图文与视频流选择、抖音视频/图文 SSR 解析、错误提示；全部使用合成 HTML/JSON，不访问网络。
- `PersistenceTest`（11 个）：保存目录校验/归一化（路径穿越、隐藏目录、非法字符、层级与长度上限、空白回退）、`StorageSettings` 相册目录生成、解析历史与下载历史的 JSON 编解码、字段保留、非法条目跳过、30/100 条上限。
- 未设置 `LIVE_TESTS=1` 时，`LiveParseTest` 的 7 个测试自动跳过（显示 SKIPPED）。

### 真实链接测试（7 个，可选）

```powershell
$env:LIVE_TESTS = "1"
.\gradlew.bat --no-daemon --console=plain :app:testDebugUnitTest `
  --tests "com.linksaver.app.core.LiveParseTest" --rerun-tasks
```

上一版本（1.0.0）开发时，7 个真实链接测试全部通过，记录如下（分享短链可能随时间失效）：

| 平台 | 测试链接 | 结果 |
| --- | --- | --- |
| 微信公众号 | `https://mp.weixin.qq.com/s/GlNS_Lzf6pacqqNCGGXD4A` | 标题/公众号名正确；21 张正文图片 + 1 个原生视频（最高画质 `f10002`，3,353,661 字节）；对视频号内容给出警告 |
| 小红书（视频笔记） | `https://xhslink.com/o/8ad8wY8euPr` | 1 个视频，1280×720 H.264，3,981,479 字节，缩略图/备份地址齐全 |
| 小红书（图文笔记） | `https://xhslink.com/o/8C75kvb5lwC` | 4 张图片，1242×1656，缩略图链接齐全 |
| 抖音 | `https://v.douyin.com/nWzAJk8H0-E/` | 短链重定向成功；1 个视频，1920×1080，地址已由 `playwm` 转为 `play` |
| 媒体下载检查 | 上述三类媒体 | 微信公众号图片/视频、小红书图片/视频均完整读取（HTTP 200，Content-Type 正确）；抖音视频读取前 256 KB 验证为 `video/mp4` |

本次 Roxy 1.1 的构建只运行了离线测试（27 个通过、7 个 live 跳过）；新增的历史/设置/外观功能没有在真机上做交互回归，详见“已知限制”。

### iOS 端验证现状

- 本机是 Windows 环境，没有 Xcode / `swiftc` / `xcodegen`，因此没有在本地运行 `xcodebuild`、iOS 模拟器或 XCTest。
- 已对 `ios/LinkSaver` 下全部 24 个 Swift 文件做 tree-sitter 语法解析（全部通过）和逐文件静态复核；同时修复了多选下载重复入队、入口视图主线程隔离等潜在问题。
- GitHub Actions 已完成真实编译：提交 `5eb273d` 的运行 [`50317151899`](https://github.com/jwy20041027-droid/LineService/actions/runs/50317151899) 在 `macos-15-intel` + Xcode 16.4 上成功生成未签名 IPA。此前两次构建失败并已修复：`DouyinParser` 的 `tryParseHtml` 改为 `throws` 且调用处补 `try`；`XhsParser` 的可选绑定改为非可选值赋值。`ThumbnailLoader` 在 async 上下文使用 `NSLock` 会产生 Swift 6 模式警告（当前 Swift 5 模式下仅警告）。
- 未运行 iOS XCTest 或模拟器测试；iOS 解析器与 Android 版本同源，但 iOS 端尚未做真实链接、下载、相册写入与历史记录的真机/模拟器回归。
- 验证命令（在已有 Swift 工具链的机器上可选，本机未执行）：`cd ios && xcodegen generate && xcodebuild -project LinkSaver.xcodeproj -scheme LinkSaver -sdk iphonesimulator build`。

## 已知限制

1. **未在真实手机/模拟器上安装运行**：构建环境没有可用的 adb 设备或模拟器。Gradle 编译、APK 签名验证、27 个离线单测均已通过；新增的历史记录、自定义保存位置、外观切换与动效、缩略图显示、MediaStore 实际入库和自适应图标在启动器中的显示效果尚未人工目视验证。解析部分的 7 个真实网络测试来自 1.0.0 阶段的同一解析核心。
2. **平台页面随时可能改版或触发风控**：只解析公开页面，不登录、不携带账号 Cookie；短链过期、页面要求验证码/安全验证、笔记被删除或仅登录可见时会返回错误提示，而不是绕过限制。
3. **微信公众号**：不支持下载视频号（`mp-common-videosnap`）和腾讯视频外链；`mpvideo` 地址带时效签名，过期后需要重新解析；视频条目的封面仅作缩略图，不会另行保存封面；纯文字文章会提示无可下载内容。
4. **小红书**：部分需要登录/授权的笔记公开页返回空的 `__INITIAL_STATE__`（实测个别图文短链如此），此时提示无法解析；实况照片 Live Photo 只保存静态封面图；视频笔记的 `imageList` 只是封面，不会作为多张图片保存；用户主页链接会被拒绝；部分长链接不带 `xsec_token` 会返回 404。
5. **抖音**：图文作品的解析逻辑已实现并通过合成数据测试，但本次没有拿到可公开访问的抖音图文真实短链做在线验证；部分短链会重定向到首页或已失效（实测旧链接出现过）；验证码/环境异常页面会提示失败；`play_addr` 默认流作为主地址，其他码率/备用地址作为回退，不保证一定选中平台最高码率；部分作品页面不提供文件大小。
6. **自定义保存位置的范围**：只能在 `Pictures/` 与 `Movies/` 下的应用自定义子目录中调整，不能选择任意外部存储根目录或通过 SAF 选择其他卷；旧版本已保存的文件不会随目录设置迁移。历史记录仅保存在本机应用私有数据中，卸载或清除应用数据会丢失；解析历史保留最近 30 条，下载记录保留最近 100 条。
7. **网络与下载**：解析和下载都依赖设备网络；媒体下载失败会尝试备用地址，再失败可点“重试”，但重试从零开始，不支持断点续传；应用被系统杀死后不保留未完成任务队列；没有代理、自定义 UA 或 Cookie 设置。
8. **界面**：Apple HIG 风格为 Compose 手绘实现，不等同于原生 iOS 系统控件；不包含 SF Pro 字体；Icon Composer 风格图标是 Android 矢量近似，不是 Apple Icon Composer 导出的分层 Liquid Glass 文件；Apple Design Resources 模板无法直接导入 Android 工程，仅作设计参考。
9. **签名**：只提供 debug 签名 APK；上架应用商店或长期分发请提供正式签名配置。

### iOS 特有

10. **未签名 IPA**：GitHub Actions 只产出未签名 IPA，必须由你用自己的证书/自签工具签名后安装；本仓库不包含 Apple 证书、描述文件或账号。
11. **iOS 构建验证范围**：iOS 已通过 GitHub Actions 的 macOS 真机 Release 编译，但本机仍无 Xcode，未运行 XCTest 或模拟器；后续 Xcode/SDK 升级可能带来新的警告或错误，需要按 `xcodebuild-log` 修正。
12. **无文件夹选择**：iOS 沙箱限制下只能自定义相册名称，不能像 Android 一样选择 `Pictures/`、`Movies/` 子目录；相册名会过滤非法字符。
13. **iOS 端未做设备回归**：编译已通过，但解析、下载、相册写入、历史记录在 iOS 真机上的实际表现尚未验证；平台页面改版、短链过期、验证码等限制与 Android 相同。
14. **格式与后台限制**：不支持 HLS 流合并、Live Photo 动态部分、断点续传和后台下载；WebP 存入相册时转 JPEG；缩略图不写入磁盘缓存；主要按 iPhone 竖屏设计，iPad 未做专门分栏布局。
15. **图标/界面**：iOS AppIcon 为脚本生成的近似“分层玻璃”图标，不是 Icon Composer 源文件；iOS 不包含 SF Pro（由系统提供字体）。

## 许可证与开源提示

- 本项目以 **MIT License** 开源，Copyright (c) 2026 **Roxy**，完整文本见 [`LICENSE`](LICENSE)。
- 欢迎学习、修改与再分发；请保留版权、署名与许可声明。应用内「设置 → 关于」与「设置 → 开源提示」也展示了署名与许可信息。
- 三个参考项目仅用于解析思路参考，其版权归各自作者所有；本项目未复制其代码文件或受版权保护的素材。
- 请仅保存你有权保存的内容；解析的是各平台公开可访问的页面，本项目不提供去水印服务承诺，也不保证所有作品都能下载。

## 设计参考

- Apple Human Interface Guidelines：<https://developer.apple.com/design/human-interface-guidelines/>
- Apple Design Resources：<https://developer.apple.com/design/resources/>
- Apple Icon Composer：<https://developer.apple.com/icon-composer/>
- 三个解析参考项目的 GitHub 仓库见上文表格。
