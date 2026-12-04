import SwiftUI

struct ToastBanner: Equatable {
    let message: String
    let systemImage: String
}

struct GlassToastPill: View {
    let banner: ToastBanner
    var usesNativeGlassEffect: Bool = false

    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    var body: some View {
        let label = HStack(spacing: 8) {
            Image(systemName: banner.systemImage)
                .font(.caption.weight(.semibold))
            Text(banner.message)
                .font(.footnote.weight(.semibold))
                .lineLimit(2)
                .multilineTextAlignment(.center)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 14)
        .padding(.vertical, 9)
        .environment(\.colorScheme, .dark)
        .allowsHitTesting(false)

        if #available(iOS 26.0, macOS 26.0, *), usesNativeGlassEffect, !reduceTransparency {
            label.background(Capsule().fill(Color.black.opacity(0.35)))
        } else {
            label
                .background(Capsule().fill(Color.black.opacity(0.45)))
                .glassCapsule(style: .ultraThin, showBorder: true, hasShadow: true)
        }
    }
}
