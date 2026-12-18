import Foundation
import Photos
import UIKit

enum PhotoSaveError: LocalizedError, Equatable {
    case denied
    case saveFailed(String)

    var errorDescription: String? {
        switch self {
        case .denied:
            return "没有相册写入权限。请到“设置 → 隐私与安全性 → 照片”中允许本应用访问照片，然后重试。"
        case .saveFailed(let message):
            return "写入系统相册失败：\(message)"
        }
    }
}

/// Saves downloaded files to the system Photos library, into an app-managed album.
///
/// Why an album and not a folder: iOS apps cannot pick an arbitrary folder in the Photos
/// library. Keeping the album name customisable gives the same "choose where it is saved"
/// control the Android version offers with its Pictures/Movies sub-folder, without breaking
/// sandboxing. Photos also indexes the assets immediately, so they appear in every gallery app.
final class PhotoLibrarySaver {
    static let shared = PhotoLibrarySaver()

    private init() {}

    func authorizationStatus() -> PHAuthorizationStatus {
        PHPhotoLibrary.authorizationStatus(for: .readWrite)
    }

    /// Requests read/write Photos access. `.limited` is accepted: the system still lets the
    /// app add new assets, and the app never needs to read existing photos.
    func requestAuthorizationIfNeeded() async -> PHAuthorizationStatus {
        let current = authorizationStatus()
        guard current == .notDetermined else { return current }
        return await withCheckedContinuation { continuation in
            PHPhotoLibrary.requestAuthorization(for: .readWrite) { status in
                continuation.resume(returning: status)
            }
        }
    }

    /// Creates the album when it does not exist. Calling this once before a batch of downloads
    /// avoids two concurrent downloads creating the same album twice.
    func ensureAlbum(named rawName: String) async throws {
        let name = SettingsStore.normalizeAlbumName(rawName)
        if fetchAlbum(named: name) != nil { return }
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            PHPhotoLibrary.shared().performChanges({
                let request = PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: name)
                _ = request
            }, completionHandler: { success, error in
                if success {
                    continuation.resume()
                } else {
                    continuation.resume(throwing: PhotoSaveError.saveFailed(error?.localizedDescription ?? "无法创建相簿「\(name)」"))
                }
            })
        }
    }

    /// Adds one downloaded image/video to the selected album. Returns a short location
    /// description that can be shown in the UI and stored in history.
    func save(fileURL: URL, mediaType: MediaType, albumName rawName: String) async throws -> String {
        let status = authorizationStatus()
        guard status == .authorized || status == .limited else {
            throw PhotoSaveError.denied
        }
        let name = SettingsStore.normalizeAlbumName(rawName)
        let existingAlbum = fetchAlbum(named: name)
        let resourceType: PHAssetResourceType = mediaType == .video ? .video : .photo

        // Photos can import WebP on recent iOS versions, but converting to JPEG first makes
        // saving reliable across iOS 16+ and avoids a failed write after a long download.
        var importURL = fileURL
        var convertedURL: URL?
        if mediaType == .image, fileURL.pathExtension.lowercased() == "webp" {
            if let image = UIImage(contentsOfFile: fileURL.path), let data = image.jpegData(compressionQuality: 0.95) {
                let target = FileManager.default.temporaryDirectory
                    .appendingPathComponent("linksaver-\(UUID().uuidString).jpg")
                if (try? data.write(to: target)) != nil {
                    importURL = target
                    convertedURL = target
                }
            }
        }
        defer {
            if let convertedURL { try? FileManager.default.removeItem(at: convertedURL) }
        }

        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            PHPhotoLibrary.shared().performChanges({
                let request = PHAssetCreationRequest.forAsset()
                let options = PHAssetResourceCreationOptions()
                options.shouldMoveFile = false
                request.addResource(with: resourceType, fileURL: importURL, options: options)
                guard let placeholder = request.placeholderForCreatedAsset else { return }
                if let album = existingAlbum {
                    let albumRequest = PHAssetCollectionChangeRequest(for: album)
                    albumRequest?.addAssets([placeholder] as NSArray)
                } else {
                    let albumRequest = PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: name)
                    albumRequest.addAssets([placeholder] as NSArray)
                }
            }, completionHandler: { success, error in
                if success {
                    continuation.resume()
                } else {
                    continuation.resume(throwing: PhotoSaveError.saveFailed(error?.localizedDescription ?? "系统相册写入失败"))
                }
            })
        }
        return "照片 App → 相簿「\(name)」"
    }

    private func fetchAlbum(named name: String) -> PHAssetCollection? {
        let options = PHFetchOptions()
        options.predicate = NSPredicate(format: "title = %@", name)
        let result = PHAssetCollection.fetchAssetCollections(with: .album, subtype: .albumRegular, options: options)
        return result.firstObject
    }
}
