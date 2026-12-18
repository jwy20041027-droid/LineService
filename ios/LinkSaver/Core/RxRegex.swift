import Foundation

/// Thin wrapper around NSRegularExpression so the parsers can be written close to their
/// Kotlin counterparts (first match, capture groups, all matches for templating).
struct RxMatch {
    let text: String
    let result: NSTextCheckingResult

    var range: NSRange { result.range }

    func group(_ index: Int) -> String? {
        guard index < result.numberOfRanges else { return nil }
        let range = result.range(at: index)
        guard range.location != NSNotFound, let swiftRange = Range(range, in: text) else { return nil }
        return String(text[swiftRange])
    }
}

struct RxRegex {
    private let regex: NSRegularExpression

    init(_ pattern: String, options: NSRegularExpression.Options = [.caseInsensitive]) {
        do {
            regex = try NSRegularExpression(pattern: pattern, options: options)
        } catch {
            fatalError("Invalid regular expression \(pattern): \(error)")
        }
    }

    func matches(in text: String) -> [RxMatch] {
        let fullRange = NSRange(location: 0, length: (text as NSString).length)
        return regex.matches(in: text, options: [], range: fullRange).map {
            RxMatch(text: text, result: $0)
        }
    }

    func first(in text: String) -> RxMatch? {
        let fullRange = NSRange(location: 0, length: (text as NSString).length)
        guard let result = regex.firstMatch(in: text, options: [], range: fullRange) else { return nil }
        return RxMatch(text: text, result: result)
    }

    func firstGroup(in text: String) -> String? {
        first(in: text)?.group(1)
    }

    func allGroups(in text: String) -> [String?] {
        matches(in: text).map { $0.group(1) }
    }

    func contains(in text: String) -> Bool {
        first(in: text) != nil
    }

    func replacingMatches(in text: String, with template: String) -> String {
        let fullRange = NSRange(location: 0, length: (text as NSString).length)
        return regex.stringByReplacingMatches(in: text, options: [], range: fullRange, withTemplate: template)
    }
}
