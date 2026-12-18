import SwiftUI
import Foundation

// MARK: - Platform identity

extension Platform {
    /// Accent colour used for chips, badges and thumbnail placeholders.
    var tint: Color {
        switch self {
        case .wechat: return Color(red: 0.03, green: 0.76, blue: 0.38)
        case .xhs: return Color(red: 1.00, green: 0.14, blue: 0.26)
        case .douyin: return Color(red: 0.10, green: 0.11, blue: 0.16)
        }
    }
}

// MARK: - Surfaces

/// Rounded, grouped-style card that automatically adapts to Light/Dark mode.
struct CardBackground: ViewModifier {
    var cornerRadius: CGFloat = 22

    func body(content: Content) -> some View {
        content
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color(.secondarySystemGroupedBackground))
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(Color.primary.opacity(0.05), lineWidth: 0.5)
            )
    }
}

extension View {
    func cardStyle(cornerRadius: CGFloat = 22) -> some View {
        modifier(CardBackground(cornerRadius: cornerRadius))
    }
}

// MARK: - Button styles

struct FilledButtonStyle: ButtonStyle {
    var tint: Color = .accentColor
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 17, weight: .semibold))
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(tint.opacity(isEnabled ? 1.0 : 0.35))
            )
            .scaleEffect(configuration.isPressed ? 0.985 : 1.0)
            .opacity(configuration.isPressed ? 0.9 : 1.0)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

struct SoftButtonStyle: ButtonStyle {
    var tint: Color = .accentColor
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(tint.opacity(isEnabled ? 1.0 : 0.4))
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
            .background(Capsule().fill(tint.opacity(isEnabled ? 0.12 : 0.05)))
            .scaleEffect(configuration.isPressed ? 0.97 : 1.0)
            .opacity(configuration.isPressed ? 0.85 : 1.0)
            .animation(.easeOut(duration: 0.15), value: configuration.isPressed)
    }
}

// MARK: - Formatting helpers

func formatByteCount(_ bytes: Int64) -> String {
    let formatter = ByteCountFormatter()
    formatter.countStyle = .file
    formatter.allowedUnits = [.useKB, .useMB, .useGB]
    formatter.isAdaptive = true
    return formatter.string(fromByteCount: max(0, bytes))
}

/// Uses only metadata reported by the page; never guesses file size.
func formatBytes(_ bytes: Int64?) -> String {
    guard let bytes, bytes > 0 else { return "大小未知" }
    return formatByteCount(bytes)
}

func formatDuration(_ milliseconds: Int64?) -> String? {
    guard let milliseconds, milliseconds > 0 else { return nil }
    let totalSeconds = max(1, Int((Double(milliseconds) / 1000.0).rounded()))
    let hours = totalSeconds / 3600
    let minutes = (totalSeconds % 3600) / 60
    let seconds = totalSeconds % 60
    if hours > 0 {
        return String(format: "%d:%02d:%02d", hours, minutes, seconds)
    }
    return String(format: "%d:%02d", minutes, seconds)
}

/// One compact metadata line, e.g. "视频 · 1080×1920 · 0:12 · 3.2 MB · MP4".
func itemDetailLine(_ item: MediaItem) -> String {
    var parts: [String] = [item.type.label]
    if let width = item.width, let height = item.height, width > 0, height > 0 {
        parts.append("\(width)×\(height)")
    }
    if let duration = formatDuration(item.durationMs) {
        parts.append(duration)
    }
    parts.append(formatBytes(item.sizeBytes))
    if let ext = item.fileExtension?.uppercased(), !ext.isEmpty {
        parts.append(ext)
    }
    return parts.joined(separator: " · ")
}

func historyDateText(_ date: Date) -> String {
    date.formatted(date: .abbreviated, time: .shortened)
}
