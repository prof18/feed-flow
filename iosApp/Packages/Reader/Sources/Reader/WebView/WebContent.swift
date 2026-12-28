import Combine
import Foundation
import UIKit
@preconcurrency import WebKit

class WebContent: NSObject, WKNavigationDelegate, WKUIDelegate, ObservableObject {
    fileprivate let webview: WKWebView
    private var observers = [NSKeyValueObservation]()
    private var subscriptions = Set<AnyCancellable>()
    private var populateBlock: ((WebContent) -> Void)?
    private var waitingForRepopulationAfterTermination = false

    var shouldBlockNavigation: ((WKNavigationAction) -> Bool)?
    var onLoadingStateChanged: ((Bool) -> Void)?
    var onContentReady: (() -> Void)?
    var view: UIView {
        webview
    }

    var transparent: Bool = false {
        didSet(old) {
            if transparent != old {
                updateTransparency()
            }
        }
    }

    @Published private(set) var info = WebViewInfo()

    init(
        transparent: Bool = false,
        allowsInlinePlayback: Bool = false,
        autoplayAllowed: Bool = false,
        allowsZooming: Bool = true
    ) {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = allowsInlinePlayback
        if autoplayAllowed {
            config.mediaTypesRequiringUserActionForPlayback = []
        }
        // Enable shared HTTP cookie storage to access Safari cookies
        config.websiteDataStore = .default()
        webview = WKWebView(frame: .zero, configuration: config)
        webview.allowsBackForwardNavigationGestures = false
        self.transparent = transparent
        super.init()
        webview.navigationDelegate = self
        webview.uiDelegate = self

        observeWebView()
        configureScrollView(allowsZooming: allowsZooming)
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(appDidForeground),
            name: UIApplication.willEnterForegroundNotification,
            object: nil
        )

        updateTransparency()
    }

    private func observeWebView() {
        observers.append(
            webview.observe(\.url) { [weak self] _, _ in
                MainActor.assumeIsolated {
                    self?.needsMetadataRefresh()
                }
            }
        )

        observers.append(
            webview.observe(\.canGoBack) { [weak self] _, val in
                let canGoBack = val.newValue ?? false
                MainActor.assumeIsolated {
                    self?.info.canGoBack = canGoBack
                }
            }
        )

        observers.append(
            webview.observe(\.canGoForward) { [weak self] _, val in
                let canGoForward = val.newValue ?? false
                MainActor.assumeIsolated {
                    self?.info.canGoForward = canGoForward
                }
            }
        )

        observers.append(
            webview.observe(\.isLoading) { [weak self] _, val in
                let isLoading = val.newValue ?? false
                MainActor.assumeIsolated {
                    self?.info.isLoading = isLoading
                    self?.onLoadingStateChanged?(isLoading)
                }
            }
        )
    }

    private func configureScrollView(allowsZooming: Bool) {
        webview.scrollView.backgroundColor = nil
        webview.scrollView.alwaysBounceHorizontal = false
        webview.scrollView.showsHorizontalScrollIndicator = false
        // UISplitViewController reports the wrong size to WKWebView which causes horizontal
        // rubberbanding on iPad. This contentInset hack prevents the issue.
        webview.scrollView.contentInset = UIEdgeInsets(top: 0, left: -1, bottom: 0, right: 0)
        if !allowsZooming {
            webview.scrollView.minimumZoomScale = 1.0
            webview.scrollView.maximumZoomScale = 1.0
        }
    }

    /// The SwiftUI views that own this object install these callbacks, and the callbacks capture
    /// those views (and with them this object), so they must be dropped when the view goes away.
    func detachHandlers() {
        shouldBlockNavigation = nil
        onLoadingStateChanged = nil
        onContentReady = nil
    }

    func load(url: URL) {
        onLoadingStateChanged?(true)
        webview.load(.init(url: url))
    }

    func load(html: String, baseURL: URL?) {
        onLoadingStateChanged?(true)
        webview.loadHTMLString(html, baseURL: baseURL)
    }

    private func updateTransparency() {
        webview.backgroundColor = transparent ? nil : UIColor.white
        webview.isOpaque = !transparent
    }

    func goBack() {
        webview.goBack()
    }

    func goForward() {
        webview.goForward()
    }

    func configure(_ block: (WKWebView) -> Void) {
        block(webview)
    }

    /// A webview's content process can be terminated while the app is in the background.
    /// `populate` allows you to handle this.
    /// Wrap your calls to load content into the webview within `populate`.
    /// The code will be called immediately, but _also_ after process termination.
    func populate(_ block: @escaping (WebContent) -> Void) {
        waitingForRepopulationAfterTermination = false
        populateBlock = block
        block(self)
    }

    @objc
    private func appDidForeground() {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
            if self.waitingForRepopulationAfterTermination, let block = self.populateBlock {
                block(self)
            }
            self.waitingForRepopulationAfterTermination = false
        }
    }

    func webView(_: WKWebView, didCommit _: WKNavigation!) {
        onLoadingStateChanged?(true)
        onContentReady?()
        needsMetadataRefresh()
    }

    func webView(_: WKWebView, didFinish _: WKNavigation!) {
        onLoadingStateChanged?(false)
        onContentReady?()
        needsMetadataRefresh()
    }

    func webView(_: WKWebView, didFail _: WKNavigation!, withError _: Error) {
        onLoadingStateChanged?(false)
        onContentReady?()
        needsMetadataRefresh()
    }

    func webView(_: WKWebView, didFailProvisionalNavigation _: WKNavigation!, withError _: Error) {
        onLoadingStateChanged?(false)
        onContentReady?()
        needsMetadataRefresh()
    }

    func webView(
        _: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        decisionHandler: @escaping @MainActor @Sendable (WKNavigationActionPolicy) -> Void
    ) {
        if navigationAction.targetFrame?.isMainFrame ?? true,
           let block = shouldBlockNavigation,
           block(navigationAction) {
            decisionHandler(.cancel)
            return
        }
        decisionHandler(.allow)
    }

    func webViewWebContentProcessDidTerminate(_: WKWebView) {
        waitingForRepopulationAfterTermination = true
        if UIApplication.shared.applicationState == .active, let block = populateBlock {
            waitingForRepopulationAfterTermination = false
            block(self)
        }
    }

    func webView(
        _: WKWebView,
        createWebViewWith _: WKWebViewConfiguration,
        for navigationAction: WKNavigationAction,
        windowFeatures _: WKWindowFeatures
    ) -> WKWebView? {
        // Load in same window:
        if let url = navigationAction.request.url {
            webview.load(.init(url: url))
        }
        return nil
    }

    private func needsMetadataRefresh() {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.01) {
            self.refreshMetadataNow()
        }
    }

    private func refreshMetadataNow() {
        info = .init(
            url: webview.url,
            title: webview.title,
            canGoBack: webview.canGoBack,
            canGoForward: webview.canGoForward,
            isLoading: webview.isLoading
        )
    }

    func evaluateJavaScript(_ script: String) {
        webview.evaluateJavaScript(script, completionHandler: nil)
    }

    /// Calls back once the loaded page has painted a frame. `didFinish` arrives before WebKit
    /// draws, so hiding a loading overlay on it alone flashes an empty web view.
    func afterNextPaint(_ completion: @escaping () -> Void) {
        webview.callAsyncJavaScript(
            "await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))",
            arguments: [:],
            in: nil,
            in: .page
        ) { [weak self] _ in
            guard let self, !self.webview.isLoading else { return }
            completion()
        }
    }

    // MARK: - File Upload Prevention

    @available(iOS 18.4, *)
    func webView(
        _: WKWebView,
        runOpenPanelWith _: WKOpenPanelParameters,
        initiatedByFrame _: WKFrameInfo,
        completionHandler: @escaping @MainActor @Sendable ([URL]?) -> Void
    ) {
        // Block all file upload attempts to prevent unwanted photo library access
        // RSS reader app should not need to upload files
        completionHandler(nil)
    }
}
