import SwiftUI

func formatMetric(_ value: Int32?) -> String {
    guard let value else { return "--" }
    return Int(value).formatted(.number.notation(.compactName))
}

struct MetricCard: View {
    let label: LocalizedStringKey
    let value: String
    let systemImage: String

    var body: some View {
        VStack(spacing: 8) {
            Image(systemName: systemImage)
                .font(.title3)
                .glassVibrancy(.secondary)
            Text(value)
                .font(.subheadline.weight(.bold))
                .glassVibrancy(.primary)
            Text(label)
                .font(.caption2.weight(.semibold))
                .glassVibrancy(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .matteSurface(cornerRadius: 12)
    }
}
