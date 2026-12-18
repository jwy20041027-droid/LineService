# 链接收藏家 · iOS 版本（Roxy 1.1 / build 3）

这是 LinkSaver 的 iOS 原生版本，使用 **SwiftUI** 编写，不依赖任何第三方库。它和 Android 版本共用同一套产品功能与解析思路：

- 粘贴微信公众号文章、小红书、抖音的分享链接或整段分享文案，自动识别平台；
- 解析并列出可下载的图片/视频（缩略图、类型、分辨率、时长、页面提供的文件大小）；
- 选择后下载，显示进度、成功/失败与重试；
- 保存到系统「照片」App，可在设置中自定义相簿名称（默认「链接收藏家」）；
- 解析记录与下载记录保存在本机（最近 30 条解析 / 100 条下载）；
- 支持跟随系统 / 浅色 / 深色外观，界面采用圆润卡片与 SwiftUI 原生动效；
- 不需要登录账号，不需要后端服务。

> 本机是 Windows 环境，无法运行 Xcode，因此 iOS 版本的编译交给 GitHub Actions 的 macOS 运行器完成；产物是**未签名 IPA**，由你用自己的证书/工具自签后安装（Sideloadly、AltStore、开发者证书重签等均可）。本次交付的未签名 IPA 已放在 `../dist/LinkSaver-1.1-unsigned.ipa`（1,096,869 字节，SHA-256 `e1afd4608b3e9897f2da380e4887f3cf0486c54687fd326f8159c33f79f39263`），来自 2026-12-18 成功的工作流运行 [`50317151899`](https://github.com/jwy20041027-droid/LineService/actions/runs/50317151899)。

## 目录结构

```
ios/
├── project.yml                 # XcodeGen 工程描述（bundle id: com.roxy.linksaver, iOS 16.0+）
├── README.md                   # 本文件
├── tools/gen_icons.py          # 生成本地 AppIcon PNG 的脚本（Python + Pillow）
└── LinkSaver/
    ├── App/LinkSaverApp.swift  # @main 入口
    ├── Core/                   # Swift 版解析核心（从 Android/Kotlin 版本 1:1 移植）
    ├── Data/                   # 下载器、相册保存、历史/设置、缩略图缓存
    ├── ViewModels/AppViewModel.swift
    ├── UI/                     # SwiftUI 页面与 HIG 样式组件
    └── Resources/Assets.xcassets/
```

## 在 GitHub 上线上编译

工作流文件：仓库根目录的 [`.github/workflows/ios-unsigned.yml`](../.github/workflows/ios-unsigned.yml)。

1. 把整个 `link-saver` 目录推送到 GitHub（可直接运行仓库根目录的 `upload-to-github.ps1` / 双击 `一键上传GitHub.cmd`）。
2. 打开仓库的 **Actions → iOS Unsigned Build**：
   - 推送到 `main` / `master` 且改动涉及 `ios/**` 或工作流文件时会自动触发；
   - 也可以在 Actions 页面点击 **Run workflow** 手动触发。
3. 工作流会依次执行：`xcodegen generate` 生成 Xcode 工程 → 用 `xcodebuild` 以 `CODE_SIGNING_ALLOWED=NO` 编译 Release 真机包 → 打包成 `Payload/LinkSaver.app` 的未签名 IPA → 上传 artifact。
4. 构建完成后，在该次运行页面底部下载 artifact **`LinkSaver-1.1-unsigned-ipa`**（zip），解压得到 `LinkSaver-1.1-unsigned.ipa`。
5. 用你自己的签名方式对这个 IPA 自签并安装到设备，例如：

   - 使用你的 Apple Developer 证书 + 描述文件通过 Xcode / `codesign` 重签；
   - 或使用你常用的自签工具（Sideloadly、AltStore 等）导入 IPA 并签名安装。

   自签工具会向你的 Apple ID 申请免费开发证书、添加你的设备 UDID 并重签；本仓库不包含任何证书、描述文件或 Apple 账号信息。首次在真机运行需要在 iOS「设置 → 通用 → VPN与设备管理」中信任对应开发者证书。

本次已验证的真实编译记录：提交 `5eb273d` 的运行 [`50317151899`](https://github.com/jwy20041027-droid/LineService/actions/runs/50317151899) 在 `macos-15-intel` + Xcode 16.4 上全部步骤成功，artifact 约 1.09 MB。此前两次构建暴露的 `DouyinParser` / `XhsParser` Swift 编译错误已修复并推送。

### 手动运行（在 Mac 上，可选）

```bash
cd ios
brew install xcodegen          # 如尚未安装
xcodegen generate
open LinkSaver.xcodeproj       # 或在 CI 中使用 xcodebuild
```

非签名真机编译命令与工作流相同：

```bash
xcodebuild -project LinkSaver.xcodeproj -scheme LinkSaver -configuration Release \
  -sdk iphoneos -destination 'generic/platform=iOS' \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" \
  DEVELOPMENT_TEAM="" build
```

## 权限

- `NSPhotoLibraryAddUsageDescription` / `NSPhotoLibraryUsageDescription`：首次保存时向用户申请相册访问权限，用于创建相簿并把图片/视频写入系统相册。
- 若用户拒绝权限，页面会提示并提供「去系统设置」按钮；再次点击下载会重新请求权限。
- 应用不请求账号、通知、定位、网络权限以外的系统能力；网络访问使用 HTTPS（ATS 默认策略，不开启明文例外）。

## iOS 端的取舍

| 主题 | Android 版本 | iOS 版本 |
| --- | --- | --- |
| 解析核心 | Kotlin（HttpURLConnection + 手写 HTML/JSON 提取） | Swift（URLSession + 同样的手写解析逻辑，未引入第三方库） |
| 参考项目 | Python 项目不能直接运行，移植为 Kotlin | Python 项目不能直接在 iOS App 内运行，移植为 Swift |
| 保存位置 | `MediaStore` 自定义 `Pictures/…`、`Movies/…` 子目录 | iOS 沙箱不允许 App 往任意文件夹写文件；统一写入系统相册，并把「保存位置」定义为相册名称（默认「链接收藏家」） |
| 界面 | Jetpack Compose 手绘 HIG 风格 | 原生 SwiftUI，使用系统控件、系统语义色、大标题与圆角卡片 |
| 工程生成 | Gradle | XcodeGen（`project.yml`），由 GitHub Actions 生成 `.xcodeproj` 并编译 |
| 历史与设置 | SharedPreferences | UserDefaults（仅保存元数据，不保存媒体文件） |

`Core/` 下的每个解析器都保留了与 Kotlin 版本对应的类名、平台识别和失败提示，便于两边对照维护。

## 测试与验证现状

- **本机没有 Xcode / Swift 编译器**，所以 iOS 代码没有在本地经过 `xcodebuild` 或 XCTest。已完成：全部 24 个 Swift 文件通过 tree-sitter Swift 语法解析、逐文件人工静态复核，以及 GitHub Actions 上的真实真机 Release 编译（运行 [`50317151899`](https://github.com/jwy20041027-droid/LineService/actions/runs/50317151899) 成功，Xcode 16.4）；解析核心、下载、相册写入、历史的 XCTest 单元测试尚未建立。
- 第一次真实编译（运行 `50314203667`）暴露了两个 Swift 编译错误：`DouyinParser.tryParseHtml` 需要 `throws` 且 `parseHtml` 中调用需要 `try`；`XhsParser` 对非可选字典的可选绑定。两处均已修复，相关提交已推送。`ThumbnailLoader` 在 async 上下文使用 `NSLock` 在 Swift 6 模式下会报错，当前 Swift 5 模式下只是警告，后续升级 Swift 语言模式时需改为受控锁。
- 解析逻辑（HTML/JS 数据提取、短链重定向、`playwm → play`、小红书流选择等）与 Android 版本同源；Android 版本的 27 个离线测试与 7 个真实链接测试已通过，但 iOS 端尚未进行真实设备/模拟器上的网络、下载与相册交互验证。

## 已知限制

1. **未签名产物**：仓库不提供、也不会自动生成已签名 IPA；你需要自签。GitHub Actions 的 macOS 运行器不会接触你的 Apple 证书。
2. **验证范围**：已在 GitHub Actions 的 macOS 运行器上通过真机 Release 编译；但本机仍无法本地编译，未运行 XCTest/模拟器，后续 Xcode 或 SDK 升级可能出现新的警告或错误，需要按 `xcodebuild-log` 修正。
3. **保存位置只能选相册名**：不能像 Android 那样指定任意文件夹；相册名限制 40 个字符并会过滤 `/ \ : * ? " < > |` 和控制字符。
4. **平台限制与 Android 相同**：只解析公开页面，不登录、不携带 Cookie；短链过期、验证码/安全验证、私密或已删除作品会解析失败；微信公众号不支持视频号和腾讯视频外链；小红书部分笔记公开页可能返回空数据；抖音部分短链可能失效。详见根目录 README 的「已知限制」。
5. **媒体格式**：网页图片按常见格式保存为 jpg/png/gif/webp；保存到相册时 WebP 会转成 JPEG，GIF 保留原文件。视频按原文件保存为 MP4；不支持 HLS(m3u8) 分片流合并、不支持 Live Photo 动态部分，也不支持断点续传。
6. **后台与并发**：下载只在应用前台进行，系统挂起/终止 App 后未完成任务不会保留；同时最多 2 个下载任务。
7. **图片/视频缩略图**：缩略图通过带平台请求头的 URLSession 加载并用 ImageIO 降采样，失败时显示平台色占位图；不缓存到磁盘。
8. **界面适配**：主要按 iPhone 竖屏设计；iPad 以兼容模式展示，未做专门的 iPad 分栏布局；未打包 SF Pro（iOS 使用系统字体，由系统提供）。
9. **图标**：iOS AppIcon 是用 `tools/gen_icons.py` 生成的 PNG 近似实现「分层玻璃」风格，不是 Apple Icon Composer 的 `.icon` 分层文件，也没有暗色/单色变体（iOS 会从主图标派生）。
10. **CI 环境**：工作流使用 `macos-15-intel` 运行器与当时最新的 Xcode；未来 Xcode 升级可能带来新的警告或错误。工作流不运行代码签名，也不会自动发布 Release。

## 许可

与 Android 工程一致，采用 MIT License，Copyright (c) 2026 Roxy。三个参考项目仅作解析思路参考，版权归其作者所有，本项目未复制其代码文件或受版权保护的素材。
