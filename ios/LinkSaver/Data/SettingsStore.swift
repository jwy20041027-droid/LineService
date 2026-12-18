import Foundation
import SwiftUI

/// Appearance preference, matching the Android app's "跟随系统 / 浅色 / 深色".
enum ThemeMode: String, Codable, CaseIterable, Identifiable {
    case system
    case light
    case dark

    var id: String { rawValue }

    var label: String {
        switch self {
        case .system: return "跟随系统"
        case .light: return "浅色"
        case .dark: return "深色"
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

struct AppSettings: Codable, Equatable {
    var themeMode: ThemeMode = .system

    /// iOS does not let an app write to arbitrary folders. Files are saved into the system
    /// Photos library; this name is the album created inside Photos for this app.
    var albumName: String = AppSettings.defaultAlbumName

    static let defaultAlbumName = "链接收藏家"
}

enum SettingsStore {
    private static let key = "linksaver.settings.v1"

    static func load() -> AppSettings {
        guard let data = UserDefaults.standard.data(forKey: key),
              let decoded = try? JSONDecoder().decode(AppSettings.self, from: data) else {
            return AppSettings()
        }
        var settings = decoded
        settings.albumName = normalizeAlbumName(settings.albumName)
        return settings
    }

    static func save(_ settings: AppSettings) {
        guard let data = try? JSONEncoder().encode(settings) else { return }
        UserDefaults.standard.set(data, forKey: key)
    }

    /// Keeps the album name to a safe, human-readable single line. Album names are not file
    /// paths on iOS, but stripping path separators/control characters avoids confusing results.
    static func normalizeAlbumName(_ raw: String) -> String {
        let forbidden = CharacterSet(charactersIn: "/\\:*?\"<>|")
            .union(.newlines)
            .union(.controlCharacters)
        let parts = raw.components(separatedBy: forbidden)
        let cleaned = parts
            .joined(separator: " ")
            .split(whereSeparator: { $0.isWhitespace })
            .joined(separator: " ")
        let limited = String(cleaned.prefix(40))
        return limited.isEmpty ? AppSettings.defaultAlbumName : limited
    }
}
