import AppIntents
import CoreModel
import SwiftUI
import WidgetKit
import WidgetShared

@main
struct DailyPhotoWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(
            kind: DailyPhotoWidgetConstants.widgetKind,
            provider: DailyPhotoTimelineProvider())
        { entry in
            DailyPhotoWidgetEntryView(entry: entry)
        }
        .configurationDisplayName(DailyPhotoWidgetStrings.displayName)
        .description(DailyPhotoWidgetStrings.description)
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
        .contentMarginsDisabled()
    }
}

private enum DailyPhotoWidgetStrings {
    static let displayName = LocalizedStringResource("Daily Photo")
    static let description = LocalizedStringResource("Displays a curated random photo from Unsplash every day.")
    static let openDailyPhotoHint = LocalizedStringResource("Open daily photo")
    static let refreshButtonLabel = LocalizedStringResource("Refresh daily photo")
    static let placeholderAttribution = LocalizedStringResource("Unsplash")
    static let unavailableMessage = LocalizedStringResource("Unable to load daily photo")
    static func photoBy(_ name: String) -> LocalizedStringResource {
        LocalizedStringResource("Photo by \(name)")
    }
}

struct DailyPhotoWidgetEntryView: View {
    let entry: DailyPhotoEntry

    @Environment(\.widgetFamily) private var family
    @Environment(\.widgetRenderingMode) private var renderingMode

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            overlayContent
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .containerBackground(for: .widget) {
            widgetBackground
        }
        .widgetURL(deepLinkURL)
        .accessibilityHint(hasPhoto ? Text(DailyPhotoWidgetStrings.openDailyPhotoHint) : Text(""))
    }

    @ViewBuilder
    private var widgetBackground: some View {
        switch entry.content {
        case .loaded(_, let cgImage):
            if renderingMode == .fullColor {
                Image(decorative: cgImage, scale: 1.0)
                    .resizable()
                    .scaledToFill()
                    .overlay(legibilityScrim)
                    .clipped()
            } else {
                Image(decorative: cgImage, scale: 1.0)
                    .resizable()
                    .scaledToFill()
                    .saturation(0.0)
                    .opacity(0.35)
                    .clipped()
            }
        case .photoOnly(let photo):
            placeholderBackground(accentColor: photo.color.map(accentColorFromHex) ?? Color.secondary.opacity(0.35))
        case .placeholder, .unavailable:
            placeholderBackground()
        }
    }

    private func placeholderBackground(accentColor: Color = Color.secondary.opacity(0.35)) -> some View {
        LinearGradient(
            colors: [
                accentColor,
                Color.secondary.opacity(0.25),
            ],
            startPoint: .topLeading,
            endPoint: .bottomTrailing)
    }

    private var legibilityScrim: some View {
        LinearGradient(
            colors: [
                Color.black.opacity(0.35),
                Color.clear,
                Color.black.opacity(0.65),
            ],
            startPoint: .top,
            endPoint: .bottom)
    }

    private var overlayContent: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Spacer()
                refreshButton
            }

            Spacer()

            attributionFooter
        }
        .padding(contentPadding)
    }

    private var refreshButton: some View {
        Button(intent: RefreshDailyPhotoIntent()) {
            Image(systemName: "arrow.clockwise")
                .font(.system(size: family == .systemSmall ? 12 : 14, weight: .semibold))
                .foregroundStyle(foregroundColor)
                .padding(family == .systemSmall ? 6 : 8)
                .background(chromePillBackground, in: Circle())
        }
        .buttonStyle(.plain)
        .widgetAccentable()
        .accessibilityLabel(Text(DailyPhotoWidgetStrings.refreshButtonLabel))
    }

    @ViewBuilder
    private var attributionFooter: some View {
        switch entry.content {
        case .loaded(let photo, _), .photoOnly(let photo):
            if family == .systemSmall {
                attributionLabel(for: photo)
            } else if let referralURL = DailyPhotoDeepLink.photographerReferralURL(baseUrlString: photo.user.links.html) {
                Link(destination: referralURL) {
                    attributionLabel(for: photo)
                }
            } else {
                attributionLabel(for: photo)
            }
        case .placeholder:
            Text(DailyPhotoWidgetStrings.placeholderAttribution)
                .font(.caption.weight(.medium))
                .foregroundStyle(foregroundColor)
                .lineLimit(1)
                .widgetAccentable()
        case .unavailable:
            Text(DailyPhotoWidgetStrings.unavailableMessage)
                .font(.caption.weight(.medium))
                .foregroundStyle(foregroundColor)
                .lineLimit(1)
                .widgetAccentable()
        }
    }

    private func attributionLabel(for photo: Photo) -> some View {
        HStack(spacing: 4) {
            Text(photo.user.name)
                .font(family == .systemSmall ? .caption2.weight(.semibold) : .caption.weight(.semibold))
                .foregroundStyle(foregroundColor)
                .lineLimit(1)
                .truncationMode(.tail)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(chromePillBackground, in: Capsule())
        .widgetAccentable()
        .accessibilityLabel(Text(DailyPhotoWidgetStrings.photoBy(photo.user.name)))
    }

    private var chromePillBackground: some ShapeStyle {
        if renderingMode == .fullColor {
            return AnyShapeStyle(.ultraThinMaterial)
        }
        return AnyShapeStyle(Color.primary.opacity(0.14))
    }

    private var foregroundColor: Color {
        renderingMode == .fullColor ? .white : .primary
    }

    private var contentPadding: CGFloat {
        family == .systemSmall ? 10 : 14
    }

    private var hasPhoto: Bool {
        switch entry.content {
        case .loaded, .photoOnly:
            true
        case .placeholder, .unavailable:
            false
        }
    }

    private var deepLinkURL: URL? {
        switch entry.content {
        case .loaded(let photo, _), .photoOnly(let photo):
            DailyPhotoDeepLink.photoURL(for: photo.id)
        case .placeholder, .unavailable:
            nil
        }
    }

    private func accentColorFromHex(_ hex: String) -> Color {
        let cleaned = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var int: UInt64 = 0
        guard cleaned.count == 6, Scanner(string: cleaned).scanHexInt64(&int) else {
            return Color.secondary.opacity(0.35)
        }
        let red = Double((int >> 16) & 0xFF) / 255.0
        let green = Double((int >> 8) & 0xFF) / 255.0
        let blue = Double(int & 0xFF) / 255.0
        return Color(red: red, green: green, blue: blue).opacity(0.85)
    }
}
