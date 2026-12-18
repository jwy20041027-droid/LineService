import Foundation

/// Small accessors on JSONSerialization dictionaries mirroring the `opt*` helpers of
/// Android's org.json that the Kotlin parsers use.
extension Dictionary where Key == String, Value == Any {
    func hasValue(_ key: String) -> Bool {
        guard let value = self[key] else { return false }
        return !(value is NSNull)
    }

    func dict(_ key: String) -> [String: Any]? {
        self[key] as? [String: Any]
    }

    func array(_ key: String) -> [Any]? {
        self[key] as? [Any]
    }

    func stringOrNull(_ key: String) -> String? {
        guard let raw = self[key], !(raw is NSNull) else { return nil }
        let text: String
        if let string = raw as? String {
            text = string
        } else if let number = raw as? NSNumber {
            text = number.stringValue
        } else {
            return nil
        }
        let value = text.trimmed
        if value.isEmpty || value.lowercased() == "null" { return nil }
        return value
    }

    func longOrNull(_ key: String) -> Int64? {
        guard let raw = self[key], !(raw is NSNull) else { return nil }
        if let number = raw as? NSNumber { return number.int64Value }
        if let string = raw as? String { return Int64(string.trimmed) }
        return nil
    }

    func intOrNull(_ key: String) -> Int? {
        guard let raw = self[key], !(raw is NSNull) else { return nil }
        if let number = raw as? NSNumber { return number.intValue }
        if let string = raw as? String { return Int(string.trimmed) }
        return nil
    }

    func boolValue(_ key: String, default fallback: Bool = false) -> Bool {
        guard let raw = self[key], !(raw is NSNull) else { return fallback }
        if let number = raw as? NSNumber { return number.boolValue }
        if let string = raw as? String {
            let lower = string.lowercased()
            return lower == "true" || lower == "1"
        }
        return fallback
    }

    func objects(_ key: String) -> [[String: Any]] {
        guard let raw = self[key] as? [Any] else { return [] }
        return raw.compactMap { $0 as? [String: Any] }
    }

    func strings(_ key: String) -> [String] {
        guard let raw = self[key] as? [Any] else { return [] }
        return raw.compactMap { $0 as? String }.filter { !$0.trimmed.isEmpty }
    }
}

extension Array where Element == Any {
    func objects() -> [[String: Any]] {
        compactMap { $0 as? [String: Any] }
    }

    func strings() -> [String] {
        compactMap { $0 as? String }.filter { !$0.trimmed.isEmpty }
    }
}
