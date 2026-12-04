import SwiftUI

struct CategoryTabButton: View {
    let title: String
    let isSelected: Bool
    let namespace: Namespace.ID
    let action: () -> Void

    @Environment(\.colorSchemeContrast) private var colorSchemeContrast

    var body: some View {
        Button(action: action) {
            Text(LocalizedStringKey(title))
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(isSelected ? GlassTheme.activePillForegroundColor : Color.secondary)
                .padding(.horizontal, 14)
                .padding(.vertical, 6)
                .background {
                    if isSelected {
                        Capsule()
                            .fill(GlassTheme.activePillFillColor)
                            .matchedGeometryEffect(id: "activeCategoryCapsule", in: namespace)
                    } else {
                        Capsule()
                            .fill(GlassTheme.subtleFillColor)
                            .overlay {
                                if colorSchemeContrast == .increased {
                                    Capsule()
                                        .strokeBorder(GlassTheme.fallbackBorderColor, lineWidth: GlassTheme.fallbackBorderWidth)
                                }
                            }
                    }
                }
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? [.isSelected, .isButton] : .isButton)
    }
}
