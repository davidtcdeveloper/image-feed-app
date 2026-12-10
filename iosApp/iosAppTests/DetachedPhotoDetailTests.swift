import shared
import XCTest
#if os(iOS)
@testable import iosApp
#elseif os(macOS)
@testable import macosApp
#endif

@MainActor
final class DetachedPhotoDetailTests: XCTestCase {
    func testWindowTitleNilPhotoReturnsPhotoDetails() {
        XCTAssertEqual(PhotoDetailsWindowTitle.format(for: nil), "Photo Details")
    }

    func testWindowTitleUsesTrimmedDescriptionFirst() {
        let photo = makePhoto(description: "  Alpine Lake  ", altDescription: "Mountain view", author: "Jane Doe")
        XCTAssertEqual(PhotoDetailsWindowTitle.format(for: photo), "Alpine Lake — Jane Doe")
    }

    func testWindowTitleFallsBackToAltDescriptionWhenDescriptionBlank() {
        let photo = makePhoto(description: "   ", altDescription: "  Sunset ridge ", author: "John Smith")
        XCTAssertEqual(PhotoDetailsWindowTitle.format(for: photo), "Sunset ridge — John Smith")
    }

    func testWindowTitleFallsBackToPhotoWhenDescriptionsMissing() {
        let photo = makePhoto(description: nil, altDescription: " \n ", author: "Alex")
        XCTAssertEqual(PhotoDetailsWindowTitle.format(for: photo), "Photo — Alex")
    }

    func testResetNotificationPostsTargetPhotoId() {
        let expectation = expectation(description: "Reset notification received")
        var receivedPhotoId: String?

        let token = NotificationCenter.default.addObserver(
            forName: DetachedPhotoDetailReset.notificationName,
            object: nil,
            queue: .main)
        { notification in
            receivedPhotoId = notification.userInfo?[DetachedPhotoDetailReset.photoIdUserInfoKey] as? String
            expectation.fulfill()
        }
        defer { NotificationCenter.default.removeObserver(token) }

        DetachedPhotoDetailReset.post(photoId: "photo-42")
        wait(for: [expectation], timeout: 1.0)
        XCTAssertEqual(receivedPhotoId, "photo-42")
    }

    private func makePhoto(description: String?, altDescription: String?, author: String) -> Photo {
        Photo(
            id: "test-1",
            createdAt: "2026-01-01T00:00:00Z",
            width: 1000,
            height: 800,
            color: "#1E1E24",
            blurHash: nil,
            description: description,
            altDescription: altDescription,
            urls: PhotoUrls(
                raw: "https://example.com/raw.jpg",
                full: "https://example.com/full.jpg",
                regular: "https://example.com/regular.jpg",
                small: "https://example.com/small.jpg",
                thumb: "https://example.com/thumb.jpg"),
            user: User(
                id: "u1",
                username: "author",
                name: author,
                portfolioUrl: nil,
                profileImage: ProfileImage(
                    small: "https://example.com/s.jpg",
                    medium: "https://example.com/m.jpg",
                    large: "https://example.com/l.jpg"),
                links: UserLinks(
                    selfLink: "https://api.unsplash.com/users/author",
                    html: "https://unsplash.com/@author",
                    photos: "https://api.unsplash.com/users/author/photos"),
                bio: nil,
                location: nil,
                totalLikes: KotlinInt(int: 20),
                totalPhotos: KotlinInt(int: 10),
                totalCollections: KotlinInt(int: 2),
                social: nil),
            links: PhotoLinks(
                selfLink: "https://api.unsplash.com/photos/test-1",
                html: "https://unsplash.com/photos/test-1",
                download: "https://unsplash.com/photos/test-1/download",
                downloadLocation: "https://api.unsplash.com/photos/test-1/download"),
            exif: nil,
            location: nil,
            tags: nil)
    }
}
