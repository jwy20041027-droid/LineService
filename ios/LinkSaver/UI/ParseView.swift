import SwiftUI
import UIKit

struct ParseView: View {
    @EnvironmentObject private var viewModel: AppViewModel
    @FocusState private var inputFocused: Bool

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                headerCard
                inputCard
                feedbackArea
                if let result = viewModel.result {
                    resultSection(result)
                    downloadBar
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 4)
            .padding(.bottom, 28)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Color(.systemGroupedBackground).ignoresSafeArea())
        .navigationTitle("链接收藏家")
        .navigationBarTitleDisplayMode(.large)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button(action: pasteFromClipboard) {
                    Image(systemName: "doc.on.clipboard")
                }
                .accessibilityLabel("粘贴剪贴板内容")
            }
        }
    }

    // MARK: - Header

    private var headerCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 12) {
                Image(systemName: "square.and.arrow.down.fill")
                    .font(.system(size: 22, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 46, height: 46)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(
                                LinearGradient(
                                    colors: [Color.blue, Color.indigo],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                )
                            )
                    )
                VStack(alignment: .leading, spacing: 2) {
                    Text("保存分享里的图片和视频")
                        .font(.headline)
                    Text("微信公众号 · 小红书 · 抖音")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
            }
            Text("粘贴分享链接或整段分享文案，自动识别平台、提取资源并保存到系统相册。解析与下载都在本机完成，不需要登录账号。")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .cardStyle()
    }

    // MARK: - Input

    private var inputCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("分享链接或文案")
                    .font(.headline)
                Spacer()
                if let link = viewModel.detectedLink {
                    PlatformBadge(platform: link.platform)
                }
            }

            ZStack(alignment: .topLeading) {
                if viewModel.input.isEmpty {
                    Text("粘贴整段分享文案，或直接输入文章 / 作品链接…")
                        .font(.system(size: 16))
                        .foregroundStyle(.tertiary)
                        .padding(.top, 8)
                        .padding(.leading, 5)
                        .allowsHitTesting(false)
                }
                TextEditor(text: $viewModel.input)
                    .font(.system(size: 16))
                    .frame(minHeight: 104, maxHeight: 150)
                    .scrollContentBackground(.hidden)
                    .focused($inputFocused)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .disabled(viewModel.parsing)
            }
            .padding(8)
            .background(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(Color(.tertiarySystemFill))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(
                        viewModel.detectedLink != nil ? Color.accentColor.opacity(0.55) : Color.clear,
                        lineWidth: 1
                    )
            )

            HStack(spacing: 10) {
                Button(action: pasteFromClipboard) {
                    Label("粘贴", systemImage: "doc.on.clipboard")
                }
                .buttonStyle(SoftButtonStyle())
                .disabled(viewModel.parsing)

                if !viewModel.input.isEmpty {
                    Button(role: .destructive) {
                        viewModel.clearInput()
                        inputFocused = false
                    } label: {
                        Label("清空", systemImage: "xmark")
                    }
                    .buttonStyle(SoftButtonStyle(tint: Color.secondary))
                    .disabled(viewModel.parsing)
                }

                Spacer(minLength: 0)

                if let link = viewModel.detectedLink {
                    Text("已识别 \(link.platform.displayName)")
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(link.platform.tint)
                        .lineLimit(1)
                }
            }

            Button {
                inputFocused = false
                viewModel.parse()
            } label: {
                HStack(spacing: 8) {
                    if viewModel.parsing {
                        ProgressView()
                            .tint(.white)
                    } else {
                        Image(systemName: "wand.and.stars")
                    }
                    Text(viewModel.parsing ? "正在解析…" : "开始解析")
                }
            }
            .buttonStyle(FilledButtonStyle())
            .disabled(viewModel.parsing || viewModel.input.trimmed.isEmpty)
        }
        .cardStyle()
    }

    // MARK: - Feedback

    @ViewBuilder
    private var feedbackArea: some View {
        if viewModel.parsing {
            HStack(spacing: 12) {
                ProgressView()
                VStack(alignment: .leading, spacing: 3) {
                    Text("正在解析分享内容")
                        .font(.subheadline.weight(.semibold))
                    Text("正在识别平台并提取可下载的图片或视频，请稍候…")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
            .cardStyle()
        }

        if let error = viewModel.parseError {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(.orange)
                VStack(alignment: .leading, spacing: 4) {
                    Text("解析失败")
                        .font(.subheadline.weight(.semibold))
                    Text(error)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
            .cardStyle()
        }
    }

    // MARK: - Result

    private func resultSection(_ result: ParsedMedia) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            resultSummary(result)

            HStack(spacing: 10) {
                Button {
                    viewModel.setAllSelected(!viewModel.allSelected)
                } label: {
                    Label(
                        viewModel.allSelected ? "取消全选" : "全选",
                        systemImage: viewModel.allSelected ? "checkmark.circle.fill" : "circle"
                    )
                }
                .buttonStyle(SoftButtonStyle())

                Text("已选 \(viewModel.selectedCount) / \(result.items.count) 项")
                    .font(.footnote)
                    .foregroundStyle(.secondary)

                Spacer(minLength: 0)
            }

            LazyVStack(spacing: 10) {
                ForEach(result.items) { item in
                    MediaRow(
                        item: item,
                        isSelected: viewModel.selectedIDs.contains(item.id),
                        state: viewModel.downloads[item.id],
                        onToggle: { viewModel.toggleSelection(item.id) },
                        onRetry: { viewModel.retryDownload(item) }
                    )
                }
            }
        }
    }

    private func resultSummary(_ result: ParsedMedia) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 12) {
                ThumbnailView(
                    url: firstThumbnail(result),
                    platform: result.platform,
                    size: 56
                )
                VStack(alignment: .leading, spacing: 5) {
                    Text(result.title)
                        .font(.headline)
                        .lineLimit(3)
                        .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: 6) {
                        PlatformBadge(platform: result.platform)
                        if let author = result.author, !author.isEmpty {
                            Text("by \(author)")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                }
                Spacer(minLength: 0)
            }

            Text("共 \(result.items.count) 项 · 图片 \(imageCount(result)) · 视频 \(videoCount(result))")
                .font(.footnote)
                .foregroundStyle(.secondary)

            if !result.warnings.isEmpty {
                VStack(alignment: .leading, spacing: 5) {
                    ForEach(Array(result.warnings.enumerated()), id: \.offset) { _, warning in
                        HStack(alignment: .top, spacing: 6) {
                            Image(systemName: "info.circle.fill")
                                .font(.caption)
                                .foregroundStyle(.orange)
                                .padding(.top, 1)
                            Text(warning)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }
            }
        }
        .cardStyle()
    }

    private func firstThumbnail(_ result: ParsedMedia) -> String? {
        guard let first = result.items.first else { return nil }
        if let thumbnail = first.thumbnailUrl, !thumbnail.isEmpty { return thumbnail }
        return first.type == .image ? first.url : nil
    }

    private func imageCount(_ result: ParsedMedia) -> Int {
        result.items.filter { $0.type == .image }.count
    }

    private func videoCount(_ result: ParsedMedia) -> Int {
        result.items.filter { $0.type == .video }.count
    }

    // MARK: - Download bar

    private var canDownloadSelected: Bool {
        let chosen = viewModel.selectedItems
        guard !chosen.isEmpty else { return false }
        for item in chosen {
            if let state = viewModel.downloads[item.id] {
                switch state {
                case .queued, .downloading:
                    continue
                case .success, .failed:
                    return true
                }
            } else {
                return true
            }
        }
        return false
    }

    private var downloadBar: some View {
        VStack(spacing: 10) {
            if viewModel.hasFailedDownloads {
                Button {
                    viewModel.retryFailed()
                } label: {
                    Label("重试失败项", systemImage: "arrow.clockwise")
                }
                .buttonStyle(SoftButtonStyle(tint: .orange))
            }

            Button {
                inputFocused = false
                viewModel.downloadSelected()
            } label: {
                Label(
                    viewModel.selectedCount > 0 ? "下载所选（\(viewModel.selectedCount) 项）" : "请先选择要下载的内容",
                    systemImage: "arrow.down.to.line"
                )
            }
            .buttonStyle(FilledButtonStyle())
            .disabled(!canDownloadSelected)

            if viewModel.activeDownloadCount > 0 {
                Text("正在下载 \(viewModel.activeDownloadCount) 项，可在上方查看每项进度")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .cardStyle()
    }

    // MARK: - Clipboard

    private func pasteFromClipboard() {
        guard let text = UIPasteboard.general.string, !text.trimmed.isEmpty else { return }
        viewModel.input = text
        inputFocused = false
    }
}

// MARK: - Media row

private struct MediaRow: View {
    let item: MediaItem
    let isSelected: Bool
    let state: DownloadState?
    let onToggle: () -> Void
    let onRetry: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Button(action: onToggle) {
                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 24, weight: .regular))
                    .foregroundStyle(isSelected ? Color.accentColor : Color(.tertiaryLabel))
                    .frame(width: 30, height: 30)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isSelected ? "取消选择" : "选择")

            ThumbnailView(url: thumbnailURL, platform: item.platform, size: 72)

            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 6) {
                    Label(item.type.label, systemImage: item.type.iconName)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(item.type == .video ? Color.accentColor : Color.green)
                    if let quality = item.qualityLabel, !quality.isEmpty {
                        Text(quality)
                            .font(.caption2.weight(.medium))
                            .foregroundStyle(.secondary)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Capsule().fill(Color(.tertiarySystemFill)))
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }

                Text(rowTitle)
                    .font(.subheadline.weight(.medium))
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)

                Text(itemDetailLine(item))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)

                downloadStatusView
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .fill(Color(.secondarySystemGroupedBackground))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(
                    isSelected ? Color.accentColor.opacity(0.35) : Color.primary.opacity(0.05),
                    lineWidth: 1
                )
        )
        .animation(.easeInOut(duration: 0.2), value: isSelected)
    }

    private var rowTitle: String {
        item.nameHint.isEmpty ? "\(item.platform.displayName) \(item.type.label)" : item.nameHint
    }

    private var thumbnailURL: String? {
        if let thumbnail = item.thumbnailUrl, !thumbnail.isEmpty { return thumbnail }
        return item.type == .image ? item.url : nil
    }

    @ViewBuilder
    private var downloadStatusView: some View {
        if let state {
            switch state {
            case .queued:
                HStack(spacing: 6) {
                    ProgressView()
                        .controlSize(.mini)
                    Text("排队中…")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            case .downloading(let downloaded, let total):
                downloadingView(downloaded: downloaded, total: total)
            case .success(let location, _):
                VStack(alignment: .leading, spacing: 2) {
                    Label("已保存到相册", systemImage: "checkmark.circle.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.green)
                    Text(location)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            case .failed(let message):
                VStack(alignment: .leading, spacing: 6) {
                    Label(message, systemImage: "exclamationmark.triangle.fill")
                        .font(.caption)
                        .foregroundStyle(.red)
                        .fixedSize(horizontal: false, vertical: true)
                    Button("重试", action: onRetry)
                        .buttonStyle(SoftButtonStyle())
                        .disabled(item.url.isEmpty)
                }
            }
        }
    }

    @ViewBuilder
    private func downloadingView(downloaded: Int64, total: Int64?) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            if let total, total > 0 {
                let fraction = min(max(Double(downloaded) / Double(total), 0), 1)
                ProgressView(value: fraction)
                    .tint(.accentColor)
                HStack {
                    Text("下载中 \(Int((fraction * 100).rounded()))%")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Spacer(minLength: 4)
                    Text("\(formatByteCount(downloaded)) / \(formatByteCount(total))")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
            } else {
                ProgressView()
                    .progressViewStyle(.linear)
                    .tint(.accentColor)
                HStack {
                    Text("下载中…")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Spacer(minLength: 4)
                    Text(formatByteCount(downloaded))
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
            }
        }
    }
}
