import Foundation
import UIKit
import ImageIO

/// Lightweight thumbnail loader with an in-memory cache.
///
/// SwiftUI's AsyncImage cannot attach per-platform Referer/User-Agent headers, and Douyin/XHS
/// thumbnails may be hotlink-protected. This loader reuses HttpClient (headers + redirects),
/// decodes only a small thumbnail with ImageIO and keeps up to 80 images in NSCache.
final class ThumbnailLoader {
    static let shared = ThumbnailLoader()

    private let cache = NSCache<NSString, UIImage>()
    private var inFlight: [String: Task<UIImage?, Never>] = [:]
    private let lock = NSLock()

    private init() {
        cache.countLimit = 80
    }

    func load(url: String, platform: Platform, maxPixel: CGFloat = 360) async -> UIImage? {
        let cacheKey = "\(url)|\(Int(maxPixel))"
        let key = cacheKey as NSString
        if let cached = cache.object(forKey: key) {
            return cached
        }

        lock.lock()
        if let running = inFlight[cacheKey] {
            lock.unlock()
            return await running.value
        }
        let task = Task<UIImage?, Never> { [maxPixel] in
            do {
                let response = try await HttpClient.get(
                    url,
                    headers: RequestHeaders.forMedia(platform),
                    maxRedirects: 5,
                    timeoutMs: 15_000
                )
                return ThumbnailLoader.downsample(data: response.body, maxPixel: maxPixel)
            } catch {
                return nil
            }
        }
        inFlight[cacheKey] = task
        lock.unlock()

        let image = await task.value
        lock.lock()
        if let image {
            cache.setObject(image, forKey: key)
        }
        inFlight[cacheKey] = nil
        lock.unlock()
        return image
    }

    private static func downsample(data: Data, maxPixel: CGFloat) -> UIImage? {
        let sourceOptions = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let source = CGImageSourceCreateWithData(data as CFData, sourceOptions) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixel,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}
