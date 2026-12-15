import SwiftUI

#if os(iOS)
struct FeedScrollTrackingModifier: ViewModifier {
    let onOffsetChange: (CGFloat) -> Void

    func body(content: Content) -> some View {
        content
            .onScrollGeometryChange(for: Int.self) { geo in
                let offset = -(geo.contentOffset.y + geo.contentInsets.top)
                return Int(offset / 8)
            } action: { _, newBucket in
                onOffsetChange(CGFloat(newBucket * 8))
            }
    }
}
#endif
