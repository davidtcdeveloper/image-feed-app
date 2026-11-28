import XCTest

final class UIWindowServerSnapshotUITests: XCTestCase {
    private static var outputDirectory: URL? {
        guard let rawPath = ProcessInfo.processInfo.environment["SNAPSHOT_OUTPUT_DIR"], !rawPath.isEmpty else {
            return nil
        }
        return URL(fileURLWithPath: rawPath, isDirectory: true)
    }

    @MainActor
    func testCaptureWindowServerGlassScreens() throws {
        let screens = [
            "photoDetails",
            "photosFeed",
            "navigationShell",
            "navigationShellSearch",
            "collectionsFeed",
            "collectionDetail",
            "favorites",
        ]

        for screen in screens {
            let app = XCUIApplication()
            app.launchArguments = ["--ui-fixture", screen]
            app.launch()

            let readyElement = app.descendants(matching: .any)["ui_fixture_ready"]
            XCTAssertTrue(readyElement.waitForExistence(timeout: 10), "Timed out waiting for fixture screen: \(screen)")
            Thread.sleep(forTimeInterval: 0.4)

            try captureScreenshot(named: "ios_window_\(screen).png", attachmentName: "window_server_\(screen)")

            if screen == "photosFeed" {
                let feedScrollView = app.scrollViews["photos_feed_scroll_view"]
                let targetScrollView = feedScrollView.exists ? feedScrollView : app.scrollViews.firstMatch
                XCTAssertTrue(targetScrollView.exists, "Expected photos feed ScrollView to exist")

                // Drag strictly inside the lower-middle grid so the gesture never touches FeedCategoryBar.
                let startCoord = targetScrollView.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.78))
                let endCoord = targetScrollView.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.25))
                startCoord.press(forDuration: 0.05, thenDragTo: endCoord)
                Thread.sleep(forTimeInterval: 0.5)

                let editorialButton = app.buttons["Editorial"]
                XCTAssertTrue(editorialButton.isSelected, "Scrolling the feed must not trigger a category pill tap")

                try captureScreenshot(
                    named: "ios_window_photosFeed_scrolled.png",
                    attachmentName: "window_server_photosFeed_scrolled")

                let natureButton = app.buttons["Nature"]
                XCTAssertTrue(natureButton.exists, "Expected Nature category button to exist")
                natureButton.tap()
                Thread.sleep(forTimeInterval: 0.4)
                XCTAssertTrue(natureButton.isSelected, "Expected Nature category to become selected after tap")
                try captureScreenshot(
                    named: "ios_window_photosFeed_topic_switch.png",
                    attachmentName: "window_server_photosFeed_topic_switch")
            }

            app.terminate()
        }
    }

    @MainActor
    private func captureScreenshot(named fileName: String, attachmentName: String) throws {
        let screenshot = XCUIScreen.main.screenshot()
        let pngData = screenshot.pngRepresentation
        XCTAssertGreaterThan(pngData.count, 1024, "Expected non-empty window-server PNG for \(attachmentName)")

        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = attachmentName
        attachment.lifetime = .keepAlways
        add(attachment)

        if let outputDir = Self.outputDirectory {
            try FileManager.default.createDirectory(at: outputDir, withIntermediateDirectories: true)
            let fileURL = outputDir.appendingPathComponent(fileName)
            try pngData.write(to: fileURL, options: .atomic)
        }
    }
}
