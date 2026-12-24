@testable import Reader
import WebKit
import XCTest

@MainActor
final class ReaderWebContentDelegateTests: XCTestCase {
    func testWebKitCanAskTheReaderForItsNavigationPolicy() throws {
        let content = WebContent()
        let webView = try XCTUnwrap(content.view as? WKWebView)
        let delegate = try XCTUnwrap(webView.navigationDelegate)

        XCTAssertTrue(delegate.responds(
            to: NSSelectorFromString("webView:decidePolicyForNavigationAction:decisionHandler:")
        ))
    }

    func testWebKitCanAskTheReaderToHandleFileUploads() throws {
        guard #available(iOS 18.4, *) else { throw XCTSkip("The file upload delegate method needs iOS 18.4") }
        let content = WebContent()
        let webView = try XCTUnwrap(content.view as? WKWebView)
        let delegate = try XCTUnwrap(webView.uiDelegate)

        XCTAssertTrue(delegate.responds(
            to: NSSelectorFromString("webView:runOpenPanelWithParameters:initiatedByFrame:completionHandler:")
        ))
    }
}
