import SwiftUI

struct HistoryView: View {
    @EnvironmentObject private var viewModel: AppViewModel
    @State private var segment = 0
    @State private var pendingAction: PendingHistoryAction?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Picker("记录类型", selection: $segment) {
                    Text("解析记录").tag(0)
                    Text("下载记录").tag(1)
                }
                .pickerStyle(.segmented)

                let isCurrentEmpty = segment == 0 ? viewModel.parseHistory.isEmpty : viewModel.downloadHistory.isEmpty
                if isCurrentEmpty {
                    EmptyStateView(
                        systemImage: segment == 0 ? "clock.arrow.circlepath" : "arrow.down.circle",
                        title: segment == 0 ? "还没有解析记录" : "还没有下载记录",
                        message: segment == 0
                            ? "成功解析过的链接会保存在这里，方便随时再次解析。"
                            : "每次下载的进度结果（成功或失败）都会记录在这里。"
                    )
                    .cardStyle()
                } else if segment == 0 {
                    LazyVStack(spacing: 10) {
                        ForEach(viewModel.parseHistory) { entry in
                            ParseHistoryCard(
                                entry: entry,
                                onReparse: { viewModel.reparseHistoryEntry(entry) },
                                onDelete: { pendingAction = .deleteParse(entry) }
                            )
                        }
                    }
                } else {
                    LazyVStack(spacing: 10) {
                        ForEach(viewModel.downloadHistory) { entry in
                            DownloadHistoryCard(
                                entry: entry,
                                onDelete: { pendingAction = .deleteDownload(entry) }
                            )
                        }
                    }
                }

                Text("历史记录只保存在本机，仅记录标题、平台、数量与保存结果等摘要；图片和视频本身保存在系统相册中。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 4)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(.horizontal, 16)
            .padding(.top, 4)
            .padding(.bottom, 28)
        }
        .background(Color(.systemGroupedBackground).ignoresSafeArea())
        .navigationTitle("历史记录")
        .navigationBarTitleDisplayMode(.large)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Menu {
                    Button(role: .destructive) {
                        pendingAction = .clear(segment)
                    } label: {
                        Label(
                            segment == 0 ? "清空解析记录" : "清空下载记录",
                            systemImage: "trash"
                        )
                    }
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
                .accessibilityLabel("更多操作")
            }
        }
        .alert(item: $pendingAction) { action in
            Alert(
                title: Text(action.title),
                message: Text(action.message),
                primaryButton: .destructive(Text(action.confirmTitle)) {
                    perform(action)
                },
                secondaryButton: .cancel(Text("取消"))
            )
        }
    }

    private func perform(_ action: PendingHistoryAction) {
        switch action {
        case .deleteParse(let entry):
            viewModel.deleteParseHistoryEntry(entry)
        case .deleteDownload(let entry):
            viewModel.deleteDownloadHistoryEntry(entry)
        case .clear(let segment):
            if segment == 0 {
                viewModel.clearParseHistory()
            } else {
                viewModel.clearDownloadHistory()
            }
        }
    }
}

private enum PendingHistoryAction: Identifiable {
    case deleteParse(ParseHistoryEntry)
    case deleteDownload(DownloadHistoryEntry)
    case clear(Int)

    var id: String {
        switch self {
        case .deleteParse(let entry): return "parse-\(entry.id)"
        case .deleteDownload(let entry): return "download-\(entry.id)"
        case .clear(let segment): return "clear-\(segment)"
        }
    }

    var title: String {
        switch self {
        case .deleteParse: return "删除这条解析记录？"
        case .deleteDownload: return "删除这条下载记录？"
        case .clear(let segment): return segment == 0 ? "清空全部解析记录？" : "清空全部下载记录？"
        }
    }

    var message: String {
        switch self {
        case .deleteParse, .deleteDownload:
            return "只会删除本机的历史记录，不会删除系统相册中已经保存的图片或视频。"
        case .clear:
            return "此操作不可撤销，但不会影响系统相册中已经保存的文件。"
        }
    }

    var confirmTitle: String {
        switch self {
        case .deleteParse, .deleteDownload: return "删除"
        case .clear(let segment): return segment == 0 ? "清空解析记录" : "清空下载记录"
        }
    }
}

// MARK: - Parse history card

private struct ParseHistoryCard: View {
    let entry: ParseHistoryEntry
    let onReparse: () -> Void
    let onDelete: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 12) {
                ThumbnailView(url: thumbnailURL, platform: entry.platform, size: 58)
                VStack(alignment: .leading, spacing: 5) {
                    HStack(spacing: 6) {
                        PlatformBadge(platform: entry.platform)
                        Spacer(minLength: 0)
                        Text(historyDateText(entry.createdAt))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    Text(entry.title)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Text("图片 \(entry.imageCount) · 视频 \(entry.videoCount)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    if let author = entry.author, !author.isEmpty {
                        Text("by \(author)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
            }

            HStack(spacing: 8) {
                Button(action: onReparse) {
                    Label("再次解析", systemImage: "arrow.clockwise")
                }
                .buttonStyle(SoftButtonStyle())
                Spacer(minLength: 0)
                Button(role: .destructive, action: onDelete) {
                    Label("删除", systemImage: "trash")
                }
                .buttonStyle(SoftButtonStyle(tint: .red))
            }
        }
        .cardStyle()
    }

    private var thumbnailURL: String? {
        if let thumbnail = entry.firstThumbnailUrl, !thumbnail.isEmpty { return thumbnail }
        return entry.firstItemType == .image ? entry.firstItemUrl : nil
    }
}

// MARK: - Download history card

private struct DownloadHistoryCard: View {
    let entry: DownloadHistoryEntry
    let onDelete: () -> Void

    private var succeeded: Bool {
        entry.status == "success"
    }

    private var displayName: String {
        entry.itemNameHint.isEmpty ? "\(entry.platform.displayName) \(entry.itemType.label)" : entry.itemNameHint
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: entry.itemType == .video ? "play.rectangle.fill" : "photo.fill")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(entry.platform.tint)
                    .frame(width: 48, height: 48)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(entry.platform.tint.opacity(0.12))
                    )

                VStack(alignment: .leading, spacing: 5) {
                    HStack(spacing: 6) {
                        Text(entry.itemType.label)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                        Spacer(minLength: 0)
                        Text(historyDateText(entry.createdAt))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    Text(displayName)
                        .font(.subheadline.weight(.medium))
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Text(entry.pageTitle)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                    HStack(spacing: 6) {
                        StatusPill(
                            text: succeeded ? "已保存" : "失败",
                            color: succeeded ? .green : .red,
                            systemImage: succeeded ? "checkmark.circle.fill" : "exclamationmark.triangle.fill"
                        )
                        if let size = entry.sizeBytes, size > 0 {
                            Text(formatBytes(size))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }

            if succeeded, let location = entry.location, !location.isEmpty {
                Label(location, systemImage: "folder")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
            } else if let message = entry.message, !message.isEmpty {
                Label(message, systemImage: "exclamationmark.triangle")
                    .font(.caption)
                    .foregroundStyle(.red)
                    .lineLimit(3)
            }

            HStack {
                Spacer(minLength: 0)
                Button(role: .destructive, action: onDelete) {
                    Label("删除", systemImage: "trash")
                }
                .buttonStyle(SoftButtonStyle(tint: .red))
            }
        }
        .cardStyle()
    }
}
