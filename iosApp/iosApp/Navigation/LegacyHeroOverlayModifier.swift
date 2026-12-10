import CoreModel
import SwiftUI

struct LegacyHeroOverlaySyncModifier: ViewModifier {
    @Binding var selectedPhoto: Photo?
    let activeDetailPresented: Binding<Bool>
    let pathCount: Int

    func body(content: Content) -> some View {
        #if os(iOS)
        if #available(iOS 18.0, *) {
            content
        } else {
            content
                .onChange(of: selectedPhoto) { _, newValue in
                    activeDetailPresented.wrappedValue = (newValue != nil)
                }
                .onChange(of: pathCount) { _, count in
                    if count > 0, selectedPhoto != nil {
                        withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) {
                            selectedPhoto = nil
                        }
                    }
                }
        }
        #else
        content
        #endif
    }
}

struct LegacyHeroPhotoDetailsOverlay: View {
    @Environment(\.appDependencies) private var dependencies
    @Binding var selectedPhoto: Photo?
    let heroNamespace: Namespace.ID
    let activePath: Binding<NavigationPath>

    var body: some View {
        #if os(iOS)
        if #unavailable(iOS 18.0), let photo = selectedPhoto {
            PhotoDetailsView(
                photoId: photo.id,
                initialPhoto: photo,
                makeViewModel: dependencies.makePhotoDetailsViewModel,
                heroNamespace: heroNamespace,
                onDismiss: {
                    withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) {
                        selectedPhoto = nil
                    }
                },
                onUserSelect: { username in
                    withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) {
                        selectedPhoto = nil
                    }
                    AppNavigationDefaults.push(.user(username: username), onto: activePath)
                },
                onTagSelect: { tag in
                    withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) {
                        selectedPhoto = nil
                    }
                    AppNavigationDefaults.push(.search(query: tag), onto: activePath)
                })
                .transition(.asymmetric(insertion: .identity, removal: .identity))
                .zIndex(1)
        }
        #endif
    }
}
