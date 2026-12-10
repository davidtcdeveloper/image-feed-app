import CoreModel
import Foundation

extension AppError {
    var localizedMessage: String {
        switch sealedType() {
        case .network:
            return String(localized: "No internet connection. Please check your network.")
        case .timeout:
            return String(localized: "The server took too long to respond. Please try again.")
        case .notFound:
            return String(localized: "The requested item could not be found.")
        case .server(let sealed):
            let format = String(localized: "Server error (%lld). Please try again later.")
            return String(format: format, Int(sealed.value.code))
        case .unknown(let sealed):
            if let raw = sealed.value.rawMessage, !raw.isEmpty {
                return raw
            }
            return String(localized: "An unexpected error occurred.")
        }
    }
}
