import FeedFlowKit
import StoreKit
import SwiftUI

struct ContentView: View {
    @Environment(AppState.self)
    private var appState
    @Environment(AudioPlaybackController.self)
    private var audioPlayback
    @Environment(BrowserSelector.self)
    private var browserSelector
    @Environment(\.openURL)
    private var openURL
    @Environment(\.scenePhase)
    private var scenePhase: ScenePhase
    @Environment(\.requestReview)
    private var requestReview

    @StateObject private var vmStoreOwner = VMStoreOwner<HomeViewModel>(Deps.shared.getHomeViewModel())
    @StateObject private var reviewVmStoreOwner = VMStoreOwner<ReviewViewModel>(Deps.shared.getReviewViewModel())
    @StateObject private var readerModeVmStoreOwner = VMStoreOwner<ReaderModeViewModel>(
        Deps.shared.getReaderModeViewModel()
    )
    @StateObject private var refreshVerificationVmStoreOwner = VMStoreOwner<FeedRefreshVerificationViewModel>(
        Deps.shared.getFeedRefreshVerificationViewModel()
    )

    @State private var notificationLinks = NotificationDeepLinkStore.shared
    @State private var hasTriggeredLaunch = false
    @State private var openingAudioEpisode = false
    @State private var isAppForeground = false
    @State private var isRecoveringFeed = false
    @State private var damagedBackupAccount: SyncAccounts?
    @State private var visibleWebsiteVerificationRequest: WebsiteVerificationRequest?
    @State private var pendingForegroundVerification: PendingFeedVerification?
    @State private var foregroundVerificationExplanationURL: String?
    private let isWebsiteVerificationAvailable = Deps.shared.getFeedRecoveryCoordinator().available

    @State private var selectedSidebarItem: SidebarSelection? = .timeline
    @State private var navDrawerState: NavDrawerState = .init(
        timeline: [],
        read: [],
        bookmarks: [],
        categories: [],
        pinnedFeedSources: [],
        feedSourcesWithoutCategory: [],
        feedSourcesByCategory: [:],
        uncategorizedPosition: 0
    )
    @State private var pendingNotificationSelection: NotificationSelectionTarget?

    var body: some View {
        RegularView(
            selectedSidebarItem: $selectedSidebarItem,
            homeViewModel: vmStoreOwner.instance,
            readerModeViewModel: readerModeVmStoreOwner.instance,
            onOpenAudioEpisode: openAudioEpisode
        )
        .overlay(alignment: .bottom) {
            SnackbarOverlay(surface: nil)
        }
        .task(id: appState.snackbarQueue.first?.id) {
            await presentSnackbar()
        }
        .task(id: appState.snackbarPresentation.isExiting ? appState.snackbarPresentation.messageID : nil) {
            await removeDismissedSnackbar()
        }
        .websiteVerificationExplanation(
            url: foregroundVerificationExplanationURL,
            identity: foregroundVerificationIdentity,
            feedLabel: foregroundVerificationFeedLabel,
            onCancel: { [pending = pendingForegroundVerification] in
                guard let pending else { return }
                refreshVerificationVmStoreOwner.instance.dismiss(pending: pending)
            },
            onConfirm: { [pending = pendingForegroundVerification] in
                guard let pending else { return }
                refreshVerificationVmStoreOwner.instance.verify(pending: pending)
            }
        )
        .onChange(of: scenePhase, initial: true) { _, newPhase in
            isAppForeground = newPhase == .active
            switch newPhase {
            case .active:
                updateForegroundVerificationExplanation()
                WebsiteVerificationPresenter.shared.update(
                    sessionID: visibleWebsiteVerificationRequest?.sessionId
                )
            case .background:
                foregroundVerificationExplanationURL = nil
                visibleWebsiteVerificationRequest = nil
                guard !WebsiteVerificationPresenter.shared.hasForegroundActiveScene else { break }
                WebsiteVerificationPresenter.shared.update(sessionID: nil)
                refreshVerificationVmStoreOwner.instance.cancel()
                Task {
                    try? await Deps.shared.getFeedRecoveryCoordinator().cancelAll()
                }
            default:
                break
            }
        }
        .onAppear {
            let savedThemeMode = vmStoreOwner.instance.getCurrentThemeMode()
            appState.updateTheme(savedThemeMode)
            consumePendingDeepLinksIfActive()
        }
        .onChange(of: scenePhase) {
            switch scenePhase {
            case .active:
                consumePendingDeepLinksIfActive()
                if !hasTriggeredLaunch {
                    hasTriggeredLaunch = true
                    vmStoreOwner.instance.onAppLaunch()
                }
            default:
                break
            }
        }
        .task {
            for await state in reviewVmStoreOwner.instance.canShowReviewDialog {
                let showReview = state as? Bool ?? false
                if showReview {
                    requestReview()
                    reviewVmStoreOwner.instance.onReviewShown()
                }
            }
        }
        .task {
            for await request in Deps.shared.getFeedRecoveryCoordinator().visibleState {
                visibleWebsiteVerificationRequest = request
                updateForegroundVerificationExplanation()
                guard isAppForeground else { continue }
                WebsiteVerificationPresenter.shared.update(sessionID: request?.sessionId)
            }
        }
        .task {
            for await failure in Deps.shared.getFeedRecoveryCoordinator().failures {
                appState.snackbarQueue.append(
                    SnackbarData(title: failure.message, subtitle: nil, showBanner: true)
                )
            }
        }
        .task {
            for await message in Deps.shared.getFeedSyncMessageQueue().userMessages {
                guard let damaged = message as? SyncResultBackupDamaged else { continue }
                damagedBackupAccount = damaged.account
            }
        }
        .task {
            for await result in Deps.shared.getFeedSyncMessageQueue().messageQueue where result.isSuccess() {
                damagedBackupAccount = nil
            }
        }
        .onChange(of: isAppForeground && damagedBackupAccount != nil) {
            showDamagedBackupMessage()
        }
        .task {
            for await pending in refreshVerificationVmStoreOwner.instance.pending {
                pendingForegroundVerification = pending.first
                updateForegroundVerificationExplanation()
            }
        }
        .task {
            for await isRecovering in refreshVerificationVmStoreOwner.instance.isRecovering {
                isRecoveringFeed = isRecovering.boolValue
                updateForegroundVerificationExplanation()
            }
        }
        .task {
            var previousEpoch: String?
            for await epoch in Deps.shared.getFeedRecoveryRepository().accountEpochState {
                if let previousEpoch, previousEpoch != epoch {
                    refreshVerificationVmStoreOwner.instance.cancel()
                    pendingForegroundVerification = nil
                    foregroundVerificationExplanationURL = nil
                    try? await Deps.shared.getFeedRecoveryCoordinator().cancelAll()
                }
                previousEpoch = epoch
            }
        }
        .task {
            for await state in vmStoreOwner.instance.navDrawerState {
                navDrawerState = state
                if let target = pendingNotificationSelection {
                    selectedSidebarItem = sidebarSelection(for: target)
                    pendingNotificationSelection = nil
                }
            }
        }
        .onChange(of: notificationLinks.pendingURL) {
            consumePendingDeepLinksIfActive()
        }
        .onChange(of: appState.widgetLinks.pendingURL) {
            consumePendingDeepLinksIfActive()
        }
        #if DEBUG
        .overlay(alignment: .bottom) {
            if let e2eSeedMessage = appState.e2eSeedMessage {
                Text(e2eSeedMessage)
                    .font(.headline)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(.regularMaterial, in: Capsule())
                    .padding(.bottom, 18)
                    .onTapGesture {
                        appState.e2eSeedMessage = nil
                    }
                    .accessibilityIdentifier(
                        e2eSeedMessage == "E2E seed complete" ? "e2e_seed_complete" : "e2e_seed_error"
                    )
            }
        }
        #endif
    }
}

private extension ContentView {
    private func presentSnackbar() async {
        guard let message = appState.snackbarQueue.first else { return }
        let presentation = appState.snackbarPresentation
        let didShow = withAnimation { presentation.show(message.id, duration: message.duration) }
        if didShow {
            AccessibilityNotification.Announcement(message.title).post()
        }
        guard presentation.messageID == message.id,
              !presentation.isExiting,
              let deadline = presentation.deadline
        else { return }

        guard (try? await ContinuousClock().sleep(until: deadline)) != nil,
              !Task.isCancelled
        else { return }
        withAnimation {
            _ = presentation.beginDismissal(message.id)
        }
    }

    private func removeDismissedSnackbar() async {
        let presentation = appState.snackbarPresentation
        guard presentation.isExiting,
              let id = presentation.messageID,
              let deadline = presentation.deadline
        else { return }

        guard (try? await ContinuousClock().sleep(until: deadline)) != nil,
              !Task.isCancelled,
              appState.snackbarQueue.first?.id == id,
              presentation.completeDismissal(id)
        else { return }
        appState.snackbarQueue.removeFirst()
    }

    private func showDamagedBackupMessage() {
        guard isAppForeground, let account = damagedBackupAccount else { return }
        damagedBackupAccount = nil
        appState.snackbarQueue.append(
            SnackbarData(
                title: feedFlowStrings.cloudBackupDamaged,
                subtitle: nil,
                showBanner: true,
                action: SnackbarAction(
                    label: feedFlowStrings.accountsManageButton,
                    isOnNewLine: true
                ) { [appState] in
                    appState.perform(.backupAccount(account))
                },
                duration: .seconds(10)
            )
        )
    }

    private func updateForegroundVerificationExplanation() {
        guard isAppForeground else { return }
        guard isWebsiteVerificationAvailable,
              !isRecoveringFeed,
              visibleWebsiteVerificationRequest == nil,
              let pendingForegroundVerification
        else {
            foregroundVerificationExplanationURL = nil
            return
        }
        foregroundVerificationExplanationURL = pendingForegroundVerification.record.effectiveUrl
    }

    private var foregroundVerificationIdentity: String? {
        guard let record = pendingForegroundVerification?.record else { return nil }
        return [record.accountEpoch, record.origin].joined(separator: "|")
    }

    private var foregroundVerificationFeedLabel: String? {
        guard let pending = pendingForegroundVerification else { return nil }
        guard pending.feedTitles.count > 1 else {
            return feedFlowStrings.feedVerificationFeed(pending.source.title)
        }
        return feedFlowStrings.feedVerificationFeeds(pending.feedTitles.joined(separator: ", "))
    }

    private func consumePendingDeepLinksIfActive() {
        guard scenePhase == .active else { return }
        if let url = notificationLinks.consume(dismissingSheetsIn: appState.widgetLinks) {
            handleFeedFlowDeepLink(url)
        }
        if let url = appState.widgetLinks.consume() {
            handleFeedFlowDeepLink(url)
        }
    }

    private func handleFeedFlowDeepLink(_ url: URL) {
        let host = url.host ?? ""
        let pathComponents = url.pathComponents.filter { $0 != "/" }

        switch host {
        case "feed":
            if let itemId = pathComponents.first {
                showFeedScreen()
                appState.navigate(route: CommonViewRoute.deepLinkFeed(itemId))
            }
        case "feedsourcefilter":
            if let feedSourceId = pathComponents.first {
                showFeedScreen()
                let target = NotificationSelectionTarget.feedSource(feedSourceId)
                pendingNotificationSelection = target
                selectedSidebarItem = sidebarSelection(for: target)
                vmStoreOwner.instance.updateFeedSourceFilter(feedSourceId: feedSourceId)
            }
        case "category":
            if let categoryId = pathComponents.first {
                showFeedScreen()
                let target = NotificationSelectionTarget.category(categoryId)
                pendingNotificationSelection = target
                selectedSidebarItem = sidebarSelection(for: target)
                vmStoreOwner.instance.updateCategoryFilter(categoryId: categoryId)
            }
        default:
            break
        }
    }

    private func openAudioEpisode(_ episode: AudioEpisode) {
        guard !openingAudioEpisode else { return }
        openingAudioEpisode = true
        Task { @MainActor in
            defer { openingAudioEpisode = false }
            do {
                let info = try await readerModeVmStoreOwner.instance.getAudioEpisodeReaderInfo(
                    feedItemId: FeedItemId(id: episode.itemId)
                )
                guard audioPlayback.episode?.itemId == episode.itemId else { return }
                guard let info else {
                    appState.emitGenericError()
                    return
                }
                let openMode = browserSelector.resolvedOpenMode(for: info)
                switch openMode {
                case .fullArticle, .feedContent:
                    readerModeVmStoreOwner.instance.loadReaderContent(urlInfo: info)
                    appState.navigate(route: CommonViewRoute.readerMode)
                default:
                    guard let url = URL(string: info.url) else {
                        appState.emitGenericError()
                        return
                    }
                    if browserSelector.opensArticleInApp(for: openMode),
                       browserSelector.isValidForInAppBrowser(url) {
                        appState.openInAppBrowser(url: url)
                    } else {
                        openURL(browserSelector.getUrlForArticleBrowser(stringUrl: info.url))
                    }
                }
            } catch is CancellationError {
                return
            } catch {
                appState.emitGenericError()
            }
        }
    }

    private func showFeedScreen() {
        appState.regularNavigationPath = NavigationPath()
    }

    private func sidebarSelection(for target: NotificationSelectionTarget) -> SidebarSelection {
        switch target {
        case let .feedSource(feedSourceId):
            return .feedSource(id: feedSourceId)
        case let .category(categoryId):
            return .category(id: categoryId)
        }
    }
}

private enum NotificationSelectionTarget {
    case feedSource(String)
    case category(String)
}
