@testable import Reader
import WebKit
import XCTest

@MainActor
final class ReaderTopInsetTests: XCTestCase {
    func testAnArticleRestingAtTheTopStaysBelowTheBars() {
        let container = WebViewContainer(frame: CGRect(x: 0, y: 0, width: 800, height: 600))
        let webView = WKWebView()
        container.topInset = 86
        container.contentView = webView

        webView.scrollView.contentOffset = .zero
        XCTAssertEqual(webView.scrollView.contentOffset.y, -86)

        webView.scrollView.contentOffset.y = 300
        XCTAssertEqual(webView.scrollView.contentOffset.y, 300)

        webView.scrollView.contentOffset = .zero
        XCTAssertEqual(webView.scrollView.contentOffset.y, 0)
    }
}
