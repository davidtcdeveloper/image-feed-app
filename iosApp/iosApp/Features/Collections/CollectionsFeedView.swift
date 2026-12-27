import CoreModel
import FeatureCollections
import SwiftUI

struct CollectionsFeedView: View {
    @Environment(\.previewSeeder) private var previewSeeder
    #if os(iOS)
    @Environment(\.horizontalSizeClass) private var sizeClass
    #endif
    @State private var containerWidth: CGFloat = 0

    @State private var viewModel: CollectionsFeedViewModel?
    private let makeViewModel: (() -> FeatureCollections.CollectionsFeedViewModel)?
    let onCollectionSelect: (String) -> Void
    let onSearchClick: () -> Void

    init(
        initialViewModel: CollectionsFeedViewModel? = nil,
        makeViewModel: (() -> FeatureCollections.CollectionsFeedViewModel)? = nil,
        onCollectionSelect: @escaping (String) -> Void,
        onSearchClick: @escaping () -> Void)
    {
        self._viewModel = State(initialValue: initialViewModel)
        self.makeViewModel = makeViewModel
        self.onCollectionSelect = onCollectionSelect
        self.onSearchClick = onSearchClick
    }

    private var columnCount: Int {
        #if os(iOS)
        AdaptiveLayoutHelper.getCollectionColumnCount(containerWidth: containerWidth, sizeClass: sizeClass)
        #else
        AdaptiveLayoutHelper.getCollectionColumnCount(containerWidth: containerWidth)
        #endif
    }

    private var cardWidth: CGFloat {
        AdaptiveLayoutHelper.calculateCollectionCardWidthPt(
            containerWidth: containerWidth,
            columnCount: columnCount)
    }

    var body: some View {
        ZStack {
            GlassTheme.canvasBackgroundColor
                .ignoresSafeArea()

            if let viewModel {
                if viewModel.collections.isEmpty, viewModel.isLoading {
                    ScrollView {
                        if columnCount > 1 {
                            HStack(alignment: .top, spacing: 16) {
                                ForEach(0..<columnCount, id: \.self) { _ in
                                    VStack(spacing: 16) {
                                        ForEach(0..<2, id: \.self) { _ in
                                            CollectionMosaicCardSkeleton()
                                        }
                                    }
                                    .frame(maxWidth: .infinity, alignment: .top)
                                }
                            }
                            .padding(.horizontal, 12)
                            .padding(.top, 10)
                        } else {
                            VStack(spacing: 16) {
                                ForEach(0..<4, id: \.self) { _ in
                                    CollectionMosaicCardSkeleton()
                                }
                            }
                            .padding(.horizontal, 12)
                            .padding(.top, 10)
                        }
                    }
                    .satinScrollEdge()
                } else if viewModel.collections.isEmpty, viewModel.error != nil {
                    ErrorView(error: viewModel.error ?? String(localized: "Failed to load collections"), onRetry: {
                        viewModel.refresh()
                    })
                } else {
                    ScrollView {
                        if containerWidth <= 0 {
                            Color.clear
                                .frame(maxWidth: .infinity, minHeight: 1)
                        } else if viewModel.collections.isEmpty {
                            VStack(spacing: 12) {
                                Image(systemName: "rectangle.stack")
                                    .font(.largeTitle)
                                    .glassVibrancy(.secondary)
                                Text("No collections found.")
                                    .font(.subheadline)
                                    .glassVibrancy(.secondary)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.top, 80)
                        } else if columnCount > 1 {
                            let chunks = AdaptiveLayoutHelper.chunkItems(
                                from: viewModel.collections,
                                batchSize: 12,
                                idOf: \.id)
                            LazyVStack(spacing: 16) {
                                ForEach(chunks) { chunk in
                                    MasonryLayout(columns: columnCount, spacing: 16) {
                                        ForEach(chunk.items) { indexed in
                                            Button {
                                                previewSeeder.seedCollection(indexed.item)
                                                onCollectionSelect(indexed.item.id)
                                            } label: {
                                                CollectionMosaicCard(
                                                    collection: indexed.item,
                                                    viewModel: viewModel,
                                                    cardWidth: cardWidth,
                                                    columnCount: columnCount,
                                                    index: indexed.index)
                                                    .feedScrollTransition()
                                            }
                                            .buttonStyle(SpringCardButtonStyle())
                                        }
                                    }
                                    .frame(maxWidth: .infinity, alignment: .top)
                                }

                                if viewModel.isLoading {
                                    ProgressView()
                                        .tint(.primary)
                                        .padding(.vertical, 16)
                                }
                            }
                            .padding(.horizontal, 12)
                            .padding(.top, 10)
                            .padding(.bottom, 80)
                        } else {
                            LazyVStack(spacing: 16) {
                                ForEach(viewModel.columnItems(for: 0, totalColumns: 1)) { indexed in
                                    Button {
                                        previewSeeder.seedCollection(indexed.item)
                                        onCollectionSelect(indexed.item.id)
                                    } label: {
                                        CollectionMosaicCard(
                                            collection: indexed.item,
                                            viewModel: viewModel,
                                            cardWidth: cardWidth,
                                            columnCount: 1,
                                            index: indexed.index)
                                            .staggeredReveal(index: indexed.index)
                                            .feedScrollTransition()
                                    }
                                    .buttonStyle(SpringCardButtonStyle())
                                }

                                if viewModel.isLoading {
                                    ProgressView()
                                        .tint(.primary)
                                        .padding(.vertical, 16)
                                }
                            }
                            .padding(.horizontal, 12)
                            .padding(.top, 10)
                            .padding(.bottom, 80)
                        }
                    }
                    .satinScrollEdge()
                    .refreshable {
                        viewModel.refresh()
                    }
                }
            } else {
                ProgressView()
                    .tint(.primary)
            }
        }
        .measureContainerWidth($containerWidth)
        .task {
            if viewModel == nil, let makeViewModel {
                viewModel = CollectionsFeedViewModel(makeViewModel: makeViewModel)
            }
        }
        .navigationTitle("COLLECTIONS")
        #if os(iOS)
        .satinNavigationBar()
        .adaptiveTabBarVisibility()
        #endif
        .toolbar {
            #if os(iOS)
            ToolbarItem(placement: .navigationBarLeading) {
                PlatformToolbarButton(systemName: "magnifyingglass", accessibilityLabel: "Search") {
                    onSearchClick()
                }
            }
            #else
            ToolbarItem(placement: .navigation) {
                PlatformToolbarButton(systemName: "magnifyingglass", accessibilityLabel: "Search") {
                    onSearchClick()
                }
            }
            #endif
        }
    }
}

struct CollectionMosaicCard: View {
    @Environment(\.containerWidth) private var containerWidth

    let collection: PhotoCollection
    let viewModel: CollectionsFeedViewModel
    var cardWidth: CGFloat?
    var columnCount: Int = 1
    var index: Int = 0

    var body: some View {
        let scale = AdaptiveLayoutHelper.displayScale()
        let widthPt = cardWidth ?? AdaptiveLayoutHelper.calculateCollectionCardWidthPt(
            containerWidth: containerWidth,
            columnCount: columnCount)
        let sideWidthPt = (widthPt - 4) / 3
        let coverWidthPt = max(120, widthPt - sideWidthPt - 4)
        let sideWidthPx = Int32(sideWidthPt * scale)
        let coverWidthPx = Int32(coverWidthPt * scale)

        VStack(alignment: .leading, spacing: 0) {
            // Mosaic previews: Left 2/3 and Right two 1/3s stacked
            HStack(spacing: 4) {
                // Large Cover Photo (Left)
                let coverUrl = collection.coverPhoto?.urls.getOptimalUrl(targetWidthPx: coverWidthPx)
                    ?? collection.previewPhotos?.first?.urls.getOptimalUrl(targetWidthPx: coverWidthPx)
                    ?? ""
                KFImage(URL(string: coverUrl))
                    .placeholder {
                        ZStack {
                            RoundedRectangle(cornerRadius: 0)
                                .fill(Color(hex: collection.coverPhoto?.color ?? "1E1E24"))
                            ProgressView()
                                .tint(.primary.opacity(0.6))
                        }
                    }
                    .fade(duration: 0.25)
                    .resizable()
                    .scaledToFill()
                    .frame(width: coverWidthPt, height: 180)
                    .clipped()

                // Two smaller thumbnails (Right stack)
                VStack(spacing: 4) {
                    // Top preview
                    if let previewPhotos = collection.previewPhotos, previewPhotos.count > 1 {
                        let topPreview = previewPhotos[1]
                        KFImage(URL(string: topPreview.urls.getOptimalUrl(targetWidthPx: sideWidthPx)))
                            .fade(duration: 0.25)
                            .resizable()
                            .scaledToFill()
                            .frame(width: sideWidthPt, height: 88)
                            .clipped()
                    } else if let previewPhotos = collection.previewPhotos, previewPhotos.count > 0 {
                        let topPreview = previewPhotos[0]
                        KFImage(URL(string: topPreview.urls.getOptimalUrl(targetWidthPx: sideWidthPx)))
                            .fade(duration: 0.25)
                            .resizable()
                            .scaledToFill()
                            .frame(width: sideWidthPt, height: 88)
                            .clipped()
                    } else {
                        Rectangle()
                            .fill(GlassTheme.subtleFillColor)
                            .frame(width: sideWidthPt, height: 88)
                    }

                    // Bottom preview
                    if let previewPhotos = collection.previewPhotos, previewPhotos.count > 2 {
                        let bottomPreview = previewPhotos[2]
                        KFImage(URL(string: bottomPreview.urls.getOptimalUrl(targetWidthPx: sideWidthPx)))
                            .fade(duration: 0.25)
                            .resizable()
                            .scaledToFill()
                            .frame(width: sideWidthPt, height: 88)
                            .clipped()
                    } else if let previewPhotos = collection.previewPhotos, previewPhotos.count > 1 {
                        let bottomPreview = previewPhotos[1]
                        KFImage(URL(string: bottomPreview.urls.getOptimalUrl(targetWidthPx: sideWidthPx)))
                            .fade(duration: 0.25)
                            .resizable()
                            .scaledToFill()
                            .frame(width: sideWidthPt, height: 88)
                            .clipped()
                    } else {
                        Rectangle()
                            .fill(GlassTheme.subtleFillColor)
                            .frame(width: sideWidthPt, height: 88)
                    }
                }
                .frame(width: sideWidthPt)
            }
            .frame(width: widthPt, height: 180)
            .clipped()

            // Collection Details
            VStack(alignment: .leading, spacing: 6) {
                Text(collection.title)
                    .font(.headline)
                    .glassVibrancy(.primary)
                    .lineLimit(1)

                if let desc = collection.descriptionText, !desc.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Text(desc)
                        .font(.subheadline)
                        .glassVibrancy(.secondary)
                        .lineLimit(2)
                }

                HStack {
                    // Curator info
                    HStack(spacing: 6) {
                        KFImage(URL(string: collection.user.profileImage.small))
                            .resizable()
                            .scaledToFill()
                            .frame(width: 24, height: 24)
                            .clipShape(Circle())

                        VStack(alignment: .leading, spacing: 1) {
                            Text("Curated by")
                                .font(.caption2)
                                .glassVibrancy(.secondary)
                            Text(collection.user.name)
                                .font(.caption.weight(.semibold))
                                .glassVibrancy(.primary)
                        }
                    }
                    .contentShape(Rectangle())
                    .onTapGesture {
                        let utmProfile = "\(collection.user.links.html)?utm_source=ImageFeedApp&utm_medium=referral"
                        if let url = URL(string: utmProfile) {
                            URLHelper.open(url)
                        }
                    }

                    Spacer()

                    // Photos count label
                    Text("\(collection.totalPhotos) Photos")
                        .font(.caption2.weight(.bold))
                        .glassVibrancy(.primary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .matteCapsule(fillColor: GlassTheme.subtleFillColor)
                }
                .padding(.top, 6)
            }
            .padding(12)
        }
        .frame(width: widthPt, alignment: .leading)
        .matteSurface(cornerRadius: 16)
        .onPaginationTrigger(
            shouldTrigger: AdaptiveLayoutHelper.shouldTriggerPagination(
                currentIndex: index,
                totalCount: viewModel.collections.count,
                columnCount: columnCount),
            onTrigger: {
                viewModel.loadNextPage()
            })
    }
}
