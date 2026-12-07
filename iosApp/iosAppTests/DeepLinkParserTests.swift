import Foundation
import XCTest
#if os(iOS)
@testable import iosApp
#elseif os(macOS)
@testable import macosApp
#endif

final class DeepLinkParserTests: XCTestCase {
    func testParsesValidPhotoId() throws {
        let url = try XCTUnwrap(URL(string: "imagefeed://photo/abc_123-XYZ"))
        XCTAssertEqual(DeepLinkParser.parsePhotoId(url), "abc_123-XYZ")
        XCTAssertEqual(DeepLinkParser.parseRoute(url), .photo(id: "abc_123-XYZ"))
    }

    func testParsesSchemeAndHostCaseInsensitively() throws {
        let url = try XCTUnwrap(URL(string: "ImageFeed://PHOTO/a1B2"))
        XCTAssertEqual(DeepLinkParser.parsePhotoId(url), "a1B2")
    }

    func testAcceptsBoundaryLengthsOneAndSixtyFour() throws {
        let oneCharURL = try XCTUnwrap(URL(string: "imagefeed://photo/a"))
        let sixtyFourCharID = String(repeating: "a", count: 64)
        let sixtyFourCharURL = try XCTUnwrap(URL(string: "imagefeed://photo/\(sixtyFourCharID)"))

        XCTAssertEqual(DeepLinkParser.parsePhotoId(oneCharURL), "a")
        XCTAssertEqual(DeepLinkParser.parsePhotoId(sixtyFourCharURL), sixtyFourCharID)
    }

    func testRejectsOversizedId() throws {
        let sixtyFiveCharID = String(repeating: "a", count: 65)
        let url = try XCTUnwrap(URL(string: "imagefeed://photo/\(sixtyFiveCharID)"))
        XCTAssertNil(DeepLinkParser.parsePhotoId(url))
        XCTAssertNil(DeepLinkParser.parseRoute(url))
    }

    func testRejectsInvalidSchemeOrHost() throws {
        let urls = try [
            XCTUnwrap(URL(string: "https://photo/abc")),
            XCTUnwrap(URL(string: "imagefeed://user/abc")),
            XCTUnwrap(URL(string: "imagefeed:///abc")),
            XCTUnwrap(URL(string: "imagefeed:photo/abc")),
        ]
        for url in urls {
            XCTAssertNil(DeepLinkParser.parsePhotoId(url), "Expected nil for \(url.absoluteString)")
        }
    }

    func testRejectsMissingBlankOrMultiSegmentPaths() throws {
        let urls = try [
            XCTUnwrap(URL(string: "imagefeed://photo")),
            XCTUnwrap(URL(string: "imagefeed://photo/")),
            XCTUnwrap(URL(string: "imagefeed://photo/abc/def")),
            XCTUnwrap(URL(string: "imagefeed://photo//abc")),
        ]
        for url in urls {
            XCTAssertNil(DeepLinkParser.parsePhotoId(url), "Expected nil for \(url.absoluteString)")
        }
    }

    func testRejectsTraversalAndInvalidCharacters() {
        let invalidURLs = [
            "imagefeed://photo/..",
            "imagefeed://photo/.",
            "imagefeed://photo/../secret",
            "imagefeed://photo/%2e%2e",
            "imagefeed://photo/abc%2Fdef",
            "imagefeed://photo/abc!",
            "imagefeed://photo/abc%20def",
        ]
        for raw in invalidURLs {
            if let url = URL(string: raw) {
                XCTAssertNil(DeepLinkParser.parsePhotoId(url), "Expected nil for \(raw)")
            }
        }
    }
}
