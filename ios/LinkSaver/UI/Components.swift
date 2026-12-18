import SwiftUI
import UIKit

/// Remote thumbnail with a platform-coloured placeholder while loading.
struct ThumbnailView: View {
    let url: String?
    let platform: Platform
    var size: CGFloat = 72

    @State private var image: UIImage?
    @State private var isLoading = false

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [platform.tint.opacity(0.95), platform.tint.opacity(0.55)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFill()
            } else if isLoading {
                ProgressView()
                    .tint(.white)
            } else {
                Image(systemName: platform.iconName)
                    .font(.system(size: size * 0.32, weight: .semibold))
                    .foregroundStyle(.white.opacity(0.92))
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(Color.white.opacity(0.10), lineWidth: 0.5)
        )
        .task(id: url) {
            image = nil
            guard let url, !url.isEmpty else {
                isLoading = false
                return
            }
            isLoading = true
            let loaded = await ThumbnailLoader.shared.load(
                url: url,
                platform: platform,
                maxPixel: size * 3
            )
            guard !Task.isCancelled else { return }
            image = loaded
            isLoading = false
        }
    }
}

struct PlatformBadge: View {
    let platform: Platform

    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: platform.iconName)
                .font(.caption2.weight(.bold))
            Text(platform.displayName)
                .font(.caption.weight(.semibold))
        }
        .foregroundStyle(platform.tint)
        .padding(.horizontal, 9)
        .padding(.vertical, 5)
        .background(Capsule().fill(platform.tint.opacity(0.12)))
    }
}

struct EmptyStateView: View {
    let systemImage: String
    let title: String
    let message: String

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: systemImage)
                .font(.system(size: 42, weight: .regular))
                .foregroundStyle(.tertiary)
            Text(title)
                .font(.headline)
            Text(message)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 48)
        .padding(.horizontal, 24)
    }
}

/// Small status pill used by rows and history entries.
struct StatusPill: View {
    let text: String
    let color: Color
    let systemImage: String

    var body: some View {
        Label(text, systemImage: systemImage)
            .font(.caption.weight(.semibold))
            .foregroundStyle(color)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(Capsule().fill(color.opacity(0.12)))
    }
}
