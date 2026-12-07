import Foundation

enum DeepLinkParser {
    private static let expectedScheme = "imagefeed"
    private static let expectedHost = "photo"
    private static let photoIdPattern = #"^[A-Za-z0-9_-]{1,64}$"#

    static func parsePhotoId(_ url: URL) -> String? {
        guard let components = URLComponents(url: url, resolvingAgainstBaseURL: false),
              let scheme = components.scheme,
              scheme.caseInsensitiveCompare(expectedScheme) == .orderedSame,
              let host = components.host,
              host.caseInsensitiveCompare(expectedHost) == .orderedSame
        else {
            return nil
        }

        let rawPath = components.percentEncodedPath
        guard rawPath.hasPrefix("/") else {
            return nil
        }

        let candidate = String(rawPath.dropFirst())
        guard candidate.range(of: photoIdPattern, options: .regularExpression) != nil else {
            return nil
        }
        return candidate
    }

    static func parseRoute(_ url: URL) -> AppRoute? {
        parsePhotoId(url).map { .photo(id: $0) }
    }
}
