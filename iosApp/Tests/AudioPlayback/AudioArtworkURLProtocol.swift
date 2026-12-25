import Foundation

/// Answers artwork requests made through `URLSession.shared` with a fixed image.
final class AudioArtworkURLProtocol: URLProtocol {
    static let host = "artwork.test"
    // Safe: the test sets it before it starts a request.
    nonisolated(unsafe) static var bytes = Data()

    override class func canInit(with request: URLRequest) -> Bool {
        request.url?.host == host
    }

    override class func canonicalRequest(for request: URLRequest) -> URLRequest {
        request
    }

    override func startLoading() {
        guard let url = request.url,
              let response = HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil) else { return }
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Self.bytes)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}
