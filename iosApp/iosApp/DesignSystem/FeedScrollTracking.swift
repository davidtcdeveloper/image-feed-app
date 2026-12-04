import SwiftUI

struct FeedScrollOffsetKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = nextValue()
    }
}

#if os(iOS)
struct FeedScrollTrackingModifier: ViewModifier {
    var coordinateSpaceName: String = "photoFeedScroll"
    let onOffsetChange: (CGFloat) -> Void

    func body(content: Content) -> some View {
        if #available(iOS 18.0, macOS 15.0, *) {
            content
                .onScrollGeometryChange(for: Int.self) { geo in
                    let offset = -(geo.contentOffset.y + geo.contentInsets.top)
                    return Int(offset / 8)
                } action: { _, newBucket in
                    onOffsetChange(CGFloat(newBucket * 8))
                }
        } else {
            content
                .coordinateSpace(name: coordinateSpaceName)
                .onPreferenceChange(FeedScrollOffsetKey.self) { offset in
                    onOffsetChange(offset)
                }
        }
    }
}
#endif
