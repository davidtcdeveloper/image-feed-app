import CoreModel
import FeatureCollections
import FeatureDetails
import FeatureFeed
import FeatureProfile
import Shared

// Centralized Swift Export package aliases so feature ViewModels, MCP transport,
// and tests avoid scattered `ExportedKotlinPackages.*` references.

typealias McpServerBridge = ExportedKotlinPackages.com.example.imagefeed.agent.McpServerBridge
typealias McpTransportBridge = ExportedKotlinPackages.com.example.imagefeed.agent.McpTransportBridge
typealias McpInboundFrame = ExportedKotlinPackages.com.example.imagefeed.agent.McpInboundFrame

typealias RandomPhotoViewModel = ExportedKotlinPackages.com.example.imagefeed.presentation.random.RandomPhotoViewModel
typealias RandomPhotoState = ExportedKotlinPackages.com.example.imagefeed.presentation.random.RandomPhotoState

typealias SharedCollectionDetailViewModel =
    ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionDetailViewModel
typealias CollectionDetailState =
    ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionDetailState
typealias CollectionHeaderState =
    ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionHeaderState
typealias CollectionPhotosState =
    ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionPhotosState
typealias CollectionDetailEffect =
    ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionDetailEffect
typealias CollectionDetailIntent =
    ExportedKotlinPackages.com.example.imagefeed.presentation.collection.CollectionDetailIntent

typealias PhotoStats = ExportedKotlinPackages.com.example.imagefeed.details.model.PhotoStats
typealias PhotoColorEngine = ExportedKotlinPackages.com.example.imagefeed.model.color.PhotoColorEngine
typealias PhotoTonalSwatch = ExportedKotlinPackages.com.example.imagefeed.model.color.PhotoTonalSwatch
typealias UserStats = ExportedKotlinPackages.com.example.imagefeed.profile.model.UserStats
