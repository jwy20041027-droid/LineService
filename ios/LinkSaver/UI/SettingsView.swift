import SwiftUI

enum AppInfo {
    static let name = "链接收藏家"
    static let version = "1.1"
    static let author = "Roxy"
    static let license = "MIT License"
}

struct SettingsView: View {
    @EnvironmentObject private var viewModel: AppViewModel
    @State private var albumDraft = ""
    @State private var showAlbumEditor = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                themeSection
                albumSection
                storageSection
                platformsSection
                limitsSection
                aboutSection
                footer
            }
            .padding(.horizontal, 16)
            .padding(.top, 4)
            .padding(.bottom, 28)
        }
        .background(Color(.systemGroupedBackground).ignoresSafeArea())
        .navigationTitle("设置")
        .navigationBarTitleDisplayMode(.large)
        .alert("自定义相簿名称", isPresented: $showAlbumEditor) {
            TextField("相簿名称", text: $albumDraft)
            Button("取消", role: .cancel) {}
            Button("保存") {
                albumDraft = viewModel.setAlbumName(albumDraft)
            }
        } message: {
            Text("新名称用于之后保存的文件；可随时恢复默认的“\(AppSettings.defaultAlbumName)”。")
        }
    }

    // MARK: - Appearance

    private var themeSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            sectionTitle("外观")
            Picker(
                "主题",
                selection: Binding(
                    get: { viewModel.settings.themeMode },
                    set: { viewModel.setThemeMode($0) }
                )
            ) {
                ForEach(ThemeMode.allCases) { mode in
                    Text(mode.label).tag(mode)
                }
            }
            .pickerStyle(.segmented)

            Text("选择“跟随系统”时，界面会随 iOS 的浅色或深色外观自动切换；也可以固定为浅色或深色。")
                .font(.caption)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .cardStyle()
    }

    // MARK: - Photo album

    private var albumSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            sectionTitle("相册")
            HStack(spacing: 12) {
                Image(systemName: "photo.stack.fill")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .background(
                        RoundedRectangle(cornerRadius: 13, style: .continuous)
                            .fill(
                                LinearGradient(
                                    colors: [Color.green, Color.teal],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                )
                            )
                    )
                VStack(alignment: .leading, spacing: 3) {
                    Text("相册名称")
                        .font(.subheadline.weight(.semibold))
                    Text("照片 App → 相簿「\(viewModel.settings.albumName)」")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                }
                Spacer(minLength: 0)
                Button("修改") {
                    albumDraft = viewModel.settings.albumName
                    showAlbumEditor = true
                }
                .buttonStyle(SoftButtonStyle())
            }

            HStack(spacing: 8) {
                Button("恢复默认") {
                    viewModel.resetAlbumName()
                    albumDraft = viewModel.settings.albumName
                }
                .buttonStyle(SoftButtonStyle(tint: Color.secondary))
                .disabled(viewModel.settings.albumName == AppSettings.defaultAlbumName)

                Spacer(minLength: 0)

                Text("实际保存位置以照片 App 为准")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
            }
        }
        .cardStyle()
    }

    // MARK: - Storage

    private var storageSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionTitle("保存位置与权限")
            infoRow(
                icon: "photo.on.rectangle.angled",
                tint: .blue,
                title: "保存到系统相册",
                detail: "文件保存到“照片”App 的相簿「\(viewModel.settings.albumName)」，不会写入应用私有目录，也不依赖第三方相册管理工具。"
            )
            infoRow(
                icon: "lock.shield",
                tint: .green,
                title: "相册权限",
                detail: "首次下载时会请求“添加照片”权限。如果之前拒绝过，请前往系统设置 → 隐私与安全性 → 照片中开启。"
            )
            infoRow(
                icon: "folder",
                tint: .orange,
                title: "关于自定义位置",
                detail: "iOS 不允许应用在相册中任意选择文件夹，因此这里通过自定义相簿名称来组织保存位置；Android 版本则支持自定义相册文件夹。"
            )
        }
        .cardStyle()
    }

    // MARK: - Platforms

    private var platformsSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionTitle("支持的平台")
            platformRow(.wechat, description: "公众号文章中的图片与内嵌视频（mpvideo）")
            platformRow(.xhs, description: "图文笔记的原图与视频笔记的视频流")
            platformRow(.douyin, description: "公开视频作品（无水印播放地址）与图文作品图片")
        }
        .cardStyle()
    }

    private func platformRow(_ platform: Platform, description: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: platform.iconName)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(platform.tint)
                .frame(width: 28, height: 24)
            VStack(alignment: .leading, spacing: 2) {
                Text(platform.displayName)
                    .font(.subheadline.weight(.medium))
                Text(description)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    // MARK: - Known limitations

    private var limitsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionTitle("已知限制")
            limitRow("微信公众号仅支持文章内嵌的 mpvideo 视频；视频号等需要微信登录的内容无法解析。")
            limitRow("小红书不支持需要登录、私密或已失效（xsec_token 过期）的笔记；图文笔记不会把视频封面当作视频下载。")
            limitRow("抖音解析基于公开分享页；页面改版或触发风控时可能暂时失败。")
            limitRow("部分平台的媒体链接有时效性，解析后建议尽快下载；下载失败可直接重试。")
            limitRow("所有解析与下载均在本机完成，不提供后端服务器、账号登录或代理服务。")
        }
        .cardStyle()
    }

    private func limitRow(_ text: String) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Circle()
                .fill(Color.secondary.opacity(0.5))
                .frame(width: 4, height: 4)
                .padding(.top, 6)
            Text(text)
                .font(.caption)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    // MARK: - About

    private var aboutSection: some View {
        VStack(alignment: .leading, spacing: 14) {
            sectionTitle("关于")
            HStack(spacing: 12) {
                Image(systemName: "square.and.arrow.down.fill")
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 56, height: 56)
                    .background(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .fill(
                                LinearGradient(
                                    colors: [Color.blue, Color.indigo],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                )
                            )
                    )
                VStack(alignment: .leading, spacing: 3) {
                    Text(AppInfo.name)
                        .font(.headline)
                    Text("版本 \(AppInfo.version)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
            }

            aboutRow("署名", AppInfo.author)
            aboutRow("开源许可", AppInfo.license)

            Divider()

            VStack(alignment: .leading, spacing: 6) {
                Text("开源说明")
                    .font(.subheadline.weight(.semibold))
                Text("本项目以 MIT License 开源，欢迎学习、修改与分发，并请保留原作者署名与许可声明。解析思路参考了公开的微信公众号文章解析、小红书下载与抖音解析项目；请仅保存你有权保存的内容，尊重原作者版权。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .cardStyle()
    }

    private func aboutRow(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label)
                .font(.subheadline)
                .foregroundStyle(.secondary)
            Spacer(minLength: 0)
            Text(value)
                .font(.subheadline.weight(.medium))
        }
    }

    // MARK: - Footer

    private var footer: some View {
        VStack(spacing: 4) {
            Text("\(AppInfo.name) \(AppInfo.version)")
                .font(.footnote.weight(.semibold))
            Text("Designed & developed by \(AppInfo.author) · \(AppInfo.license)")
                .font(.caption)
                .foregroundStyle(.secondary)
            Text("仅做本地解析与下载，不收集、不上传任何数据")
                .font(.caption2)
                .foregroundStyle(.tertiary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 4)
    }

    // MARK: - Building blocks

    private func sectionTitle(_ text: String) -> some View {
        Text(text)
            .font(.footnote.weight(.semibold))
            .foregroundStyle(.secondary)
            .padding(.leading, 4)
    }

    private func infoRow(icon: String, tint: Color, title: String, detail: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(tint)
                .frame(width: 28, height: 24)
            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.subheadline.weight(.medium))
                Text(detail)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}
