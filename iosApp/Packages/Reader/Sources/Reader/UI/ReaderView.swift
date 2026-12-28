import SwiftUI
import UIKit

public struct ReaderView<BottomAccessory: View, TextSettingsModifier: ViewModifier>: View {
    @Binding var readerStatus: ReaderStatus
    var options: ReaderViewOptions
    var themeColors: ReaderThemeColors
    var scripts: ReaderViewScripts
    var actions: ReaderViewActions
    var isBookmarked: Bool
    var fontSize: Double
    var lineHeight: Double
    var defaultFontSize: Double
    var defaultLineHeight: Double
    var headlineFontId: String
    var bodyFontId: String
    var defaultHeadlineFontId: String
    var defaultBodyFontId: String
    var titleFontSize: Double
    var defaultTitleFontSize: Double
    @Binding var showFontSizeMenu: Bool
    var openInBrowser: (URL) -> Void
    var bottomAccessory: BottomAccessory
    var isBottomAccessoryVisible: Bool
    var textSettingsModifier: TextSettingsModifier

    @State private var webContent: WebContent?
    @State private var topContentInset: CGFloat = 0
    @State private var lastArticle: DisplayedArticle?
    @State private var lastUrl: URL?
    @State private var allowsPlaceholder = true
    @State private var placeholderDelay: Task<Void, Never>?
    @State private var fontScriptTask: Task<Void, Never>?
    /// Opens tall so the preview, both font rows and the sliders fit without scrolling.
    @State private var textSettingsDetent: PresentationDetent = .large

    private static var readerSpace: String {
        "readerBody"
    }

    private var isFetching: Bool {
        readerStatus == .fetching
    }

    /// While the next article loads, the url-based toolbar items keep the previous url (disabled)
    /// so the bars don't shrink and grow back on every Next/Previous.
    private var toolbarUrl: URL? {
        isFetching ? lastUrl : readerStatus.getUrl()
    }

    public init(
        readerStatus: Binding<ReaderStatus>,
        options: ReaderViewOptions,
        themeColors: ReaderThemeColors,
        scripts: ReaderViewScripts,
        actions: ReaderViewActions,
        isBookmarked: Bool,
        fontSize: Double,
        lineHeight: Double,
        defaultFontSize: Double,
        defaultLineHeight: Double,
        headlineFontId: String,
        bodyFontId: String,
        defaultHeadlineFontId: String,
        defaultBodyFontId: String,
        titleFontSize: Double = 32,
        defaultTitleFontSize: Double = 32,
        showFontSizeMenu: Binding<Bool>,
        openInBrowser: @escaping (URL) -> Void,
        isBottomAccessoryVisible: Bool = true,
        textSettingsModifier: TextSettingsModifier = EmptyModifier(),
        @ViewBuilder bottomAccessory: () -> BottomAccessory
    ) {
        _readerStatus = readerStatus
        self.options = options
        self.themeColors = themeColors
        self.scripts = scripts
        self.actions = actions
        self.isBookmarked = isBookmarked
        self.fontSize = fontSize
        self.lineHeight = lineHeight
        self.defaultFontSize = defaultFontSize
        self.defaultLineHeight = defaultLineHeight
        self.headlineFontId = headlineFontId
        self.bodyFontId = bodyFontId
        self.defaultHeadlineFontId = defaultHeadlineFontId
        self.defaultBodyFontId = defaultBodyFontId
        self.titleFontSize = titleFontSize
        self.defaultTitleFontSize = defaultTitleFontSize
        _showFontSizeMenu = showFontSizeMenu
        self.openInBrowser = openInBrowser
        self.bottomAccessory = bottomAccessory()
        self.isBottomAccessoryVisible = isBottomAccessoryVisible
        self.textSettingsModifier = textSettingsModifier
    }

    public var body: some View {
        if #available(iOS 26, *) {
            readerBody
                .modifier(
                    ReaderBottomAccessoryModifier(accessory: bottomAccessory, isVisible: isBottomAccessoryVisible)
                )
        } else {
            readerBody
                .safeAreaInset(edge: .bottom, spacing: 0) {
                    VStack(spacing: 10) {
                        if isBottomAccessoryVisible {
                            bottomAccessory
                        }
                        ReaderCompactNavigationToolbar(
                            actions: actions,
                            toolbarUrl: toolbarUrl,
                            isFetching: isFetching,
                            openInBrowser: openInBrowser
                        )
                    }
                }
        }
    }

    private var readerBody: some View {
        ZStack {
            Color(ReaderTheme.background)
                .overlay(content)
                // Measured against the safe-area-sized ZStack in one layout pass: how far the surface
                // reaches above it is the height of the bars it now runs beneath.
                .onGeometryChange(for: CGFloat.self) { [readerSpace = Self.readerSpace] proxy in
                    max(0, -proxy.frame(in: .named(readerSpace)).minY)
                } action: { inset in
                    topContentInset = inset
                }
                // The web views inset their own content, so the article scrolls beneath the floating bars.
                .ignoresSafeArea(.container, edges: isiOS26OrLater() ? .vertical : [])
                .overlay(loader)
                .navigationBarTitleDisplayMode(.inline)
                .onChange(of: readerStatus) { _, status in
                    switch status {
                    case .contentUnavailable, .failedToExtractContent:
                        lastArticle = nil
                    case .fetching:
                        delayPlaceholderIfSwitching()
                    case .extractedContent:
                        break
                    }
                    if !isFetching {
                        lastUrl = status.getUrl()
                    }
                }
                .onAppear {
                    if !isFetching {
                        lastUrl = readerStatus.getUrl()
                    }
                }
                .onChange(of: themeColors) { _, newValue in
                    webContent?.applyTheme(newValue)
                }
                .onChange(of: scripts.stateUpdate) { _, script in
                    webContent?.applyStateUpdate(script)
                }
        }
        .coordinateSpace(.named(Self.readerSpace))
        .toolbar {
            if isiOS26OrLater() {
                ReaderIOS26Toolbar(
                    actions: actions,
                    readerStatus: readerStatus,
                    isBookmarked: isBookmarked,
                    toolbarUrl: toolbarUrl,
                    isFetching: isFetching,
                    openInBrowser: openInBrowser,
                    showFontSizeMenu: $showFontSizeMenu,
                    textSettings: { textSettingsPopoverContent }
                )
            } else {
                ReaderLegacyToolbar(
                    actions: actions,
                    readerStatus: readerStatus,
                    isBookmarked: isBookmarked,
                    toolbarUrl: toolbarUrl,
                    isFetching: isFetching,
                    showFontSizeMenu: $showFontSizeMenu,
                    textSettings: { textSettingsPopoverContent }
                )
            }
        }
        .modifier(ReaderFixedToolbarModifier())
    }

    /// The article the reader web view shows. While the next article is fetched it keeps the last
    /// one, so Next/Previous reuse the same web view (and its WebKit process) instead of creating
    /// one per article; the loader covers it in the meantime.
    private var displayedArticle: DisplayedArticle? {
        switch readerStatus {
        case let .extractedContent(html, baseURL, _, contentId):
            DisplayedArticle(html: html, baseURL: baseURL, contentId: contentId)
        case .fetching:
            lastArticle
        case .contentUnavailable, .failedToExtractContent:
            nil
        }
    }

    /// The reader web view is also mounted, still empty, during the first fetch, so WebKit starts
    /// up while the article is extracted.
    private var showsReaderWebView: Bool {
        displayedArticle != nil || readerStatus == .fetching
    }

    @ViewBuilder private var content: some View {
        if showsReaderWebView {
            let article = displayedArticle
            ReaderWebView(
                article: article,
                allowsPlaceholder: allowsPlaceholder,
                onLinkClicked: onLinkClicked,
                onImageClicked: options.onImageClicked,
                topInset: topContentInset,
                onWebContentReady: { content in
                    webContent = content
                    content.applyTheme(themeColors)
                    content.applyStateUpdate(scripts.stateUpdate)
                }
            )
            .onChange(of: article) { _, article in
                lastArticle = article
            }
            .onAppear {
                lastArticle = article
            }
        } else {
            switch readerStatus {
            case .fetching, .extractedContent:
                EmptyView()
            case .contentUnavailable:
                ReaderContentUnavailableView(strings: actions.strings)
            case let .failedToExtractContent(url):
                FallbackWebView(
                    url: url,
                    onLinkClicked: onLinkClicked,
                    topInset: topContentInset
                )
            }
        }
    }

    private var loader: some View {
        let isVisible = isFetching && allowsPlaceholder
        return ReaderPlaceholder()
            .opacity(isVisible ? 1 : 0)
            .animation(.default, value: isVisible)
    }

    /// On Next/Previous the current article stays up for a moment: if the next one is ready quickly
    /// the reader switches straight to it, and the placeholder only appears for a slower load.
    private func delayPlaceholderIfSwitching() {
        placeholderDelay?.cancel()
        guard lastArticle != nil else {
            allowsPlaceholder = true
            return
        }
        allowsPlaceholder = false
        placeholderDelay = Task {
            try? await Task.sleep(for: .milliseconds(150))
            guard !Task.isCancelled else { return }
            allowsPlaceholder = true
        }
    }

    private func onLinkClicked(_ url: URL) {
        options.onLinkClicked?(url)
    }

    /// A popover beside the More button in regular width, so the article stays visible; a sheet in compact width.
    private var textSettingsPopoverContent: some View {
        ReaderTextSettingsSheet(
            settings: textSettings,
            defaults: defaultTextSettings,
            actions: actions,
            lineHeightLabel: scripts.lineHeightLabel,
            pageUpdates: pageTextUpdates,
            isPresented: $showFontSizeMenu
        )
        .modifier(textSettingsModifier)
        .frame(idealWidth: 380, idealHeight: 740)
        .presentationCompactAdaptation(.sheet)
        .presentationDetents([.medium, .large], selection: $textSettingsDetent)
        .presentationBackground(Color(.secondarySystemBackground))
    }

    private var textSettings: ReaderTextSettings {
        ReaderTextSettings(
            fontSize: fontSize,
            lineHeight: lineHeight,
            titleFontSize: titleFontSize,
            headlineFontId: headlineFontId,
            bodyFontId: bodyFontId
        )
    }

    private var defaultTextSettings: ReaderTextSettings {
        ReaderTextSettings(
            fontSize: defaultFontSize,
            lineHeight: defaultLineHeight,
            titleFontSize: defaultTitleFontSize,
            headlineFontId: defaultHeadlineFontId,
            bodyFontId: defaultBodyFontId
        )
    }

    private var pageTextUpdates: ReaderPageTextUpdates {
        ReaderPageTextUpdates(
            fontSize: { webContent?.evaluateJavaScript(scripts.fontSize(Int($0))) },
            lineHeight: { webContent?.evaluateJavaScript(scripts.lineHeight(Int($0))) },
            titleFontSize: { webContent?.evaluateJavaScript(scripts.titleFontSize(Int($0))) },
            fontFamily: { updateFontFamilyWithJS(bodyFontId: $0, headlineFontId: $1) }
        )
    }

    /// A slow script for an uncached font must not land after a newer selection.
    private func updateFontFamilyWithJS(bodyFontId: String, headlineFontId: String) {
        fontScriptTask?.cancel()
        fontScriptTask = Task {
            let script = await scripts.fontFamily(bodyFontId, headlineFontId)
            guard !Task.isCancelled else { return }
            webContent?.evaluateJavaScript(script)
        }
    }
}

public extension ReaderView where BottomAccessory == EmptyView, TextSettingsModifier == EmptyModifier {
    init(
        readerStatus: Binding<ReaderStatus>,
        options: ReaderViewOptions,
        themeColors: ReaderThemeColors,
        scripts: ReaderViewScripts,
        actions: ReaderViewActions,
        isBookmarked: Bool,
        fontSize: Double,
        lineHeight: Double,
        defaultFontSize: Double,
        defaultLineHeight: Double,
        headlineFontId: String,
        bodyFontId: String,
        defaultHeadlineFontId: String,
        defaultBodyFontId: String,
        titleFontSize: Double = 32,
        defaultTitleFontSize: Double = 32,
        showFontSizeMenu: Binding<Bool>,
        openInBrowser: @escaping (URL) -> Void
    ) {
        self.init(
            readerStatus: readerStatus,
            options: options,
            themeColors: themeColors,
            scripts: scripts,
            actions: actions,
            isBookmarked: isBookmarked,
            fontSize: fontSize,
            lineHeight: lineHeight,
            defaultFontSize: defaultFontSize,
            defaultLineHeight: defaultLineHeight,
            headlineFontId: headlineFontId,
            bodyFontId: bodyFontId,
            defaultHeadlineFontId: defaultHeadlineFontId,
            defaultBodyFontId: defaultBodyFontId,
            titleFontSize: titleFontSize,
            defaultTitleFontSize: defaultTitleFontSize,
            showFontSizeMenu: showFontSizeMenu,
            openInBrowser: openInBrowser,
            isBottomAccessoryVisible: false,
            bottomAccessory: { EmptyView() }
        )
    }
}
