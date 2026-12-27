import Foundation
import RevenueCat

/// Receives one UTF-8 JSON string, on any thread. The string is valid only during the call.
public typealias StoreReply = @convention(c) (UnsafePointer<CChar>) -> Void

private struct Reply: Sendable {
    let callback: StoreReply

    init(_ callback: @escaping StoreReply) {
        self.callback = callback
    }

    func send(status: String, packages: [[String: String]]? = nil) {
        var reply: [String: Any] = ["status": status]
        reply["packages"] = packages
        guard let data = try? JSONSerialization.data(withJSONObject: reply) else { return }
        String(decoding: data, as: UTF8.self).withCString { callback($0) }
    }
}

/// An empty id means the current offering.
private func loadOffering(_ id: String) async throws -> Offering? {
    let offerings = try await Purchases.shared.offerings()
    return id.isEmpty ? offerings.current : offerings.offering(identifier: id)
}

@_cdecl("feedflow_store_start")
public func startStore(_ apiKey: UnsafePointer<CChar>) {
    guard !Purchases.isConfigured else { return }
    Purchases.configure(
        with: Configuration.Builder(withAPIKey: String(cString: apiKey))
            .with(storeKitVersion: .storeKit2)
    )
}

@_cdecl("feedflow_store_load")
public func loadPackages(_ offering: UnsafePointer<CChar>, _ callback: @escaping StoreReply) {
    let offeringId = String(cString: offering)
    let reply = Reply(callback)
    // Purchases.shared stops the app when it is not configured.
    guard Purchases.isConfigured else { return reply.send(status: "unavailable") }
    Task {
        guard let packages = try? await loadOffering(offeringId)?.availablePackages, !packages.isEmpty else {
            return reply.send(status: "unavailable")
        }
        reply.send(status: "ok", packages: packages.map {
            [
                "id": $0.identifier,
                "title": $0.storeProduct.localizedTitle,
                "price": $0.storeProduct.localizedPriceString,
            ]
        })
    }
}

@_cdecl("feedflow_store_buy")
public func buyPackage(
    _ offering: UnsafePointer<CChar>,
    _ package: UnsafePointer<CChar>,
    _ callback: @escaping StoreReply
) {
    let offeringId = String(cString: offering)
    let packageId = String(cString: package)
    let reply = Reply(callback)
    guard Purchases.isConfigured else { return reply.send(status: "unavailable") }
    Task { @MainActor in
        // Kept apart from the purchase: when this fails, nothing was charged.
        let packages = try? await loadOffering(offeringId)?.availablePackages
        guard let package = packages?.first(where: { $0.identifier == packageId }) else {
            return reply.send(status: "unavailable")
        }
        do {
            let result = try await Purchases.shared.purchase(package: package)
            reply.send(status: result.userCancelled ? "cancelled" : "purchased")
        } catch ErrorCode.purchaseCancelledError {
            reply.send(status: "cancelled")
        } catch ErrorCode.paymentPendingError {
            reply.send(status: "pending")
        } catch {
            reply.send(status: "failed")
        }
    }
}
