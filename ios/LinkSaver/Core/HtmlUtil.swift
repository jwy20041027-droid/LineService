import Foundation

/// HTML / JavaScript helpers shared by the three Swift parsers.
///
/// This is a line-for-line port of the Android `HtmlUtil.kt`. The reference projects use
/// Python libraries (BeautifulSoup, json, yt-dlp) which are unavailable in an iOS app; all
/// three share pages expose either HTML attributes or server-rendered JSON, so a focused set
/// of string helpers is enough and keeps the parsers testable without a backend.
enum HtmlUtil {
    private static let entityRegex = RxRegex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);", options: [])
    private static let tagRegex = RxRegex("<[^>]*>", options: [])
    private static let whitespaceRegex = RxRegex("\\s+", options: [])
    private static let svgSuffixRegex = RxRegex("\\.svg(?:$|[?#])", options: [.caseInsensitive])

    private static let namedEntities: [String: String] = [
        "amp": "&",
        "lt": "<",
        "gt": ">",
        "quot": "\"",
        "apos": "'",
        "nbsp": "\u{00A0}",
        "ensp": "\u{2002}",
        "emsp": "\u{2003}",
        "hellip": "\u{2026}",
        "mdash": "\u{2014}",
        "ndash": "\u{2013}",
        "ldquo": "\u{201C}",
        "rdquo": "\u{201D}",
        "lsquo": "\u{2018}",
        "rsquo": "\u{2019}",
        "middot": "\u{00B7}",
        "copy": "\u{00A9}",
        "reg": "\u{00AE}",
        "trade": "\u{2122}",
        "times": "\u{00D7}",
        "divide": "\u{00F7}",
        "deg": "\u{00B0}",
        "laquo": "\u{00AB}",
        "raquo": "\u{00BB}",
        "bull": "\u{2022}"
    ]

    static func decodeEntities(_ input: String) -> String {
        guard input.contains("&") else { return input }
        let matches = entityRegex.matches(in: input)
        guard !matches.isEmpty else { return input }
        let ns = input as NSString
        let out = NSMutableString()
        var cursor = 0
        for match in matches {
            let range = match.range
            if range.location > cursor {
                out.append(ns.substring(with: NSRange(location: cursor, length: range.location - cursor)))
            }
            let body = match.group(1) ?? ""
            let replacement: String
            if let codePoint = codePoint(of: body), codePoint >= 1, codePoint <= 0x10FFFF,
               let scalar = UnicodeScalar(UInt32(codePoint)) {
                replacement = String(scalar)
            } else if let named = namedEntities[body.lowercased()] {
                replacement = named
            } else {
                replacement = match.group(0) ?? ""
            }
            out.append(replacement)
            cursor = range.location + range.length
        }
        if cursor < ns.length {
            out.append(ns.substring(from: cursor))
        }
        return out as String
    }

    private static func codePoint(of body: String) -> Int? {
        if body.lowercased().hasPrefix("#x") {
            return Int(body.dropFirst(2), radix: 16)
        }
        if body.hasPrefix("#") {
            return Int(body.dropFirst(1))
        }
        return nil
    }

    static func stripTags(_ input: String) -> String {
        let withoutTags = tagRegex.replacingMatches(in: input, with: " ")
        return whitespaceRegex.replacingMatches(in: decodeEntities(withoutTags), with: " ").trimmed
    }

    /// Reads an HTML attribute value (double-quoted, single-quoted or unquoted).
    static func attr(_ tag: String, _ name: String) -> String? {
        let escaped = NSRegularExpression.escapedPattern(for: name)
        let pattern = "(?:^|[\\s<])\(escaped)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))"
        let regex = RxRegex(pattern, options: [.caseInsensitive])
        guard let match = regex.first(in: tag) else { return nil }
        let raw = match.group(1) ?? match.group(2) ?? match.group(3)
        return raw.map { decodeEntities($0) }
    }

    static func metaContent(_ html: String, _ key: String) -> String? {
        let tagRegex = RxRegex("<meta\\b[^>]*>", options: [.caseInsensitive])
        for match in tagRegex.matches(in: html) {
            guard let tag = match.group(0) else { continue }
            guard let name = attr(tag, "property") ?? attr(tag, "name") ?? attr(tag, "itemprop") else { continue }
            if name.lowercased() == key.lowercased(), let content = attr(tag, "content")?.trimmed, !content.isEmpty {
                return content
            }
        }
        return nil
    }

    /// Decodes JavaScript string escapes such as \x26, \u0026, \/ and \" inside a document.
    static func decodeJsEscapes(_ input: String) -> String {
        guard input.contains("\\") else { return input }
        let source = Array(input.utf16)
        var out: [UInt16] = []
        out.reserveCapacity(source.count)
        var i = 0

        func isHex(_ unit: UInt16) -> Bool {
            (unit >= 48 && unit <= 57) || (unit >= 65 && unit <= 70) || (unit >= 97 && unit <= 102)
        }
        func hexValue(_ unit: UInt16) -> UInt16 {
            if unit >= 48 && unit <= 57 { return unit - 48 }
            if unit >= 65 && unit <= 70 { return unit - 55 }
            return unit - 87
        }

        while i < source.count {
            let c = source[i]
            guard c == 92, i + 1 < source.count else {
                out.append(c)
                i += 1
                continue
            }
            let next = source[i + 1]
            switch next {
            case 120: // \xHH
                if i + 3 < source.count, isHex(source[i + 2]), isHex(source[i + 3]) {
                    out.append(hexValue(source[i + 2]) * 16 + hexValue(source[i + 3]))
                    i += 4
                } else {
                    out.append(120)
                    i += 2
                }
            case 117: // \uHHHH
                if i + 5 < source.count, isHex(source[i + 2]), isHex(source[i + 3]),
                   isHex(source[i + 4]), isHex(source[i + 5]) {
                    let value = (hexValue(source[i + 2]) << 12) | (hexValue(source[i + 3]) << 8)
                        | (hexValue(source[i + 4]) << 4) | hexValue(source[i + 5])
                    out.append(value)
                    i += 6
                } else {
                    out.append(117)
                    i += 2
                }
            case 110: out.append(10); i += 2   // \n
            case 114: out.append(13); i += 2   // \r
            case 116: out.append(9); i += 2    // \t
            case 98: out.append(8); i += 2     // \b
            case 102: out.append(12); i += 2   // \f
            default:
                // \/, \", \', \\ and unknown escapes keep the escaped character itself.
                out.append(next)
                i += 2
            }
        }
        return String(decoding: out, as: UTF16.self)
    }

    /// Trims, unescapes and normalizes a URL to HTTPS. Only http/https URLs are accepted.
    static func normalizeUrl(_ raw: String?) -> String? {
        guard let raw else { return nil }
        var value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { return nil }
        let initialLower = value.lowercased()
        if initialLower.hasPrefix("data:") || initialLower.hasPrefix("javascript:") { return nil }
        value = decodeJsEscapes(value)
        value = decodeEntities(value)
        while value.contains("\\/") {
            value = value.replacingOccurrences(of: "\\/", with: "/")
        }
        if value.hasPrefix("//") {
            value = "https:" + value
        }
        if value.lowercased().hasPrefix("http://") {
            value = "https://" + String(value.dropFirst(7))
        }
        guard value.lowercased().hasPrefix("https://") else { return nil }
        value = value.trimmingCharacters(in: .whitespacesAndNewlines)
        let trailing: Set<Character> = [",", ";", "，", "。", "；"]
        while let last = value.last, trailing.contains(last) {
            value.removeLast()
        }
        guard value.count >= 10, value.count <= 8192 else { return nil }
        if value.contains(where: { $0.isWhitespace || $0 == "\"" || $0 == "'" || $0 == "<" || $0 == ">" }) {
            return nil
        }
        return value
    }

    static func decodePercent(_ raw: String) -> String {
        raw.replacingOccurrences(of: "+", with: "%2B").removingPercentEncoding ?? raw
    }

    /// Returns the host part of an absolute URL in lower case, or nil for malformed input.
    static func hostOf(_ url: String) -> String? {
        guard let host = URL(string: url)?.host?.lowercased(), !host.isEmpty else { return nil }
        return host
    }

    static func hostMatches(_ host: String?, _ domain: String) -> Bool {
        guard let host else { return false }
        let h = host.lowercased()
        let d = domain.lowercased()
        return h == d || h.hasSuffix("." + d)
    }

    /// Extracts a balanced {...} blob that follows `marker`, skipping braces inside quoted
    /// strings. Used to read `window.__INITIAL_STATE__` and `window._ROUTER_DATA` without JS.
    static func extractBalancedJson(_ html: String, marker: String) -> String? {
        let ns = html as NSString
        let markerRange = ns.range(of: marker)
        guard markerRange.location != NSNotFound else { return nil }
        let searchStart = markerRange.location + markerRange.length
        guard searchStart <= ns.length else { return nil }
        let braceRange = ns.range(of: "{", options: [], range: NSRange(location: searchStart, length: ns.length - searchStart))
        guard braceRange.location != NSNotFound else { return nil }
        let betweenLength = braceRange.location - searchStart
        guard betweenLength <= 200 else { return nil }
        if betweenLength > 0 {
            let between = ns.substring(with: NSRange(location: searchStart, length: betweenLength))
            if between.contains(";") || between.contains("}") { return nil }
        }

        var depth = 0
        var inString = false
        var quote: unichar = 34
        var escaped = false
        var i = braceRange.location
        while i < ns.length {
            let c = ns.character(at: i)
            if inString {
                if escaped {
                    escaped = false
                } else if c == 92 {
                    escaped = true
                } else if c == quote {
                    inString = false
                }
                i += 1
                continue
            }
            if c == 34 || c == 39 {
                inString = true
                quote = c
            } else if c == 123 {
                depth += 1
            } else if c == 125 {
                depth -= 1
                if depth == 0 {
                    return ns.substring(with: NSRange(location: braceRange.location, length: i - braceRange.location + 1))
                }
            }
            i += 1
        }
        return nil
    }

    /// Converts JavaScript object literals into JSON by replacing bare `undefined`, `NaN`
    /// and `Infinity` tokens outside string literals with `null` (XHS emits `undefined`).
    static func jsToJson(_ raw: String) -> String {
        let units = Array(raw.utf16)
        let undefinedToken = Array("undefined".utf16)
        let nanToken = Array("NaN".utf16)
        let infinityToken = Array("Infinity".utf16)
        let nullToken = Array("null".utf16)
        var out: [UInt16] = []
        out.reserveCapacity(units.count + 16)
        var i = 0
        var quote: UInt16?

        func isIdentifierPart(_ unit: UInt16) -> Bool {
            if unit == 95 || unit == 36 { return true }
            guard let scalar = UnicodeScalar(unit) else { return false }
            return CharacterSet.alphanumerics.contains(scalar)
        }
        func matchesToken(_ token: [UInt16], at index: Int) -> Bool {
            guard index + token.count <= units.count else { return false }
            for offset in 0..<token.count where units[index + offset] != token[offset] {
                return false
            }
            let beforeOK = index == 0 || !isIdentifierPart(units[index - 1])
            let after = index + token.count
            let afterOK = after >= units.count || !isIdentifierPart(units[after])
            return beforeOK && afterOK
        }

        while i < units.count {
            let c = units[i]
            if let activeQuote = quote {
                out.append(c)
                if c == 92, i + 1 < units.count {
                    out.append(units[i + 1])
                    i += 2
                    continue
                }
                if c == activeQuote { quote = nil }
                i += 1
                continue
            }
            if c == 34 || c == 39 {
                quote = c
                out.append(c)
                i += 1
                continue
            }
            if matchesToken(undefinedToken, at: i) {
                out.append(contentsOf: nullToken)
                i += undefinedToken.count
                continue
            }
            if matchesToken(nanToken, at: i) {
                out.append(contentsOf: nullToken)
                i += nanToken.count
                continue
            }
            if matchesToken(infinityToken, at: i) {
                out.append(contentsOf: nullToken)
                i += infinityToken.count
                continue
            }
            out.append(c)
            i += 1
        }
        return String(decoding: out, as: UTF16.self)
    }

    /// Decodes a JavaScript/JSON string literal's escapes for text fields.
    static func decodeEmbeddedText(_ raw: String) -> String {
        decodeEntities(decodeJsEscapes(raw)).trimmed
    }
}
