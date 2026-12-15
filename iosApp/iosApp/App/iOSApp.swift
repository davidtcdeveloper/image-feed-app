import Foundation
import SwiftUI

@main
enum AppleAppEntryPoint {
    static func main() {
        if CommandLine.arguments.contains("--mcp") {
            let exitCode = McpHeadlessRunner.run()
            Foundation.exit(exitCode)
        }

        IOSApp.main()
    }
}

struct IOSApp: App {
    init() {}

    var body: some Scene {
        Self.mainWindowScene

        #if os(macOS)
        Self.detachedPhotoDetailScene
            .commandsRemoved()
            .defaultSize(width: 1000, height: 700)
            .defaultLaunchBehavior(.suppressed)
        #else
        Self.detachedPhotoDetailScene
        #endif
    }

    static var mainWindowScene: some Scene {
        WindowGroup {
            #if DEBUG
            if let fixtureScreen = requestedFixtureScreen {
                UIPreviewFixtures.makeView(for: fixtureScreen)
                    .accessibilityIdentifier("ui_fixture_ready")
            } else {
                rootView
                    #if os(macOS)
                    .handlesExternalEvents(
                        preferring: ["photo"],
                        allowing: ["photo"])
                    #endif
            }
            #else
            rootView
                #if os(macOS)
                .handlesExternalEvents(
                    preferring: ["photo"],
                    allowing: ["photo"])
                #endif
            #endif
        }
        #if os(macOS)
        .handlesExternalEvents(matching: ["photo"])
        #endif
    }

    static var detachedPhotoDetailScene: some Scene {
        WindowGroup(id: "photo-detail", for: String.self) { $photoId in
            #if DEBUG
            let isFixtureActive = requestedFixtureScreen != nil
            #else
            let isFixtureActive = false
            #endif
            DetachedPhotoDetailSceneContent(photoId: photoId, isFixtureActive: isFixtureActive)
                .environment(\.appDependencies, AppDependencies.live)
                .environment(\.previewSeeder, AppDependencies.live.previewSeeder)
        }
    }

    private static var rootView: some View {
        Group {
            #if os(iOS)
            ContentView()
            #else
            MacOSContentView()
            #endif
        }
        .environment(\.appDependencies, AppDependencies.live)
        .environment(\.previewSeeder, AppDependencies.live.previewSeeder)
    }

    #if DEBUG
    private static var requestedFixtureScreen: UIFixtureScreen? {
        let args = ProcessInfo.processInfo.arguments
        guard let flagIndex = args.firstIndex(of: "--ui-fixture"),
              flagIndex + 1 < args.count
        else {
            return nil
        }
        return UIFixtureScreen(rawValue: args[flagIndex + 1])
    }
    #endif
}

private struct DetachedPhotoDetailSceneContent: View {
    let photoId: String?
    let isFixtureActive: Bool

    @Environment(\.dismissWindow) private var dismissWindow

    var body: some View {
        if !isFixtureActive,
           let trimmedId = photoId?.trimmingCharacters(in: .whitespacesAndNewlines),
           !trimmedId.isEmpty
        {
            DetachedPhotoDetailWindowView(photoId: trimmedId)
        } else {
            Color.clear
                .task {
                    dismissWindow()
                }
        }
    }
}
