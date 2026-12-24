import AVFoundation
import Foundation
import MediaPlayer
import XCTest

final class AudioPlaybackControllerTests: XCTestCase {
    @MainActor private static var isAudioStackWarm = false

    @MainActor
    override func setUp() async throws {
        try await super.setUp()
        try await Self.warmUpAudioStack()
    }

    /// On a cold CI simulator the first audio session activation, now-playing session, media load and seek can
    /// block the main thread for tens of seconds, eating whichever test runs first's wait deadline. Pay that cost
    /// once, untimed, through the same controller path the tests wait on: a bare AVPlayer load is not enough.
    @MainActor
    private static func warmUpAudioStack() async throws {
        guard !isAudioStackWarm else { return }
        isAudioStackWarm = true
        let generator = TestSpeechAudioGenerator()
        let controller = AudioPlaybackController(
            positionStore: TestAudioPlaybackPositionStore(),
            speechGenerator: generator,
            speechText: { _, content in [content] }
        )
        defer { controller.stop() }
        controller.toggleSpeech(itemId: "warm-up", title: "Warm-up", content: "warm-up", subtitle: nil, artworkURL: nil)
        try await generator.waitForRequestCount(1)
        try generator.emit()
        generator.complete()
        let deadline = ContinuousClock.now + .seconds(120)
        while controller.player.timeControlStatus != .playing, ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(50))
        }
    }

    @MainActor
    func testTogglingEpisodeWithChangedDisplayMetadataPausesWithoutReplacingAudio() {
        let store = TestAudioPlaybackPositionStore()
        store.positions["episode"] = 12000
        let controller = AudioPlaybackController(positionStore: store)
        defer { controller.stop() }
        let selected = episode("episode")
        controller.toggle(selected)
        let originalItem = controller.player.currentItem
        let updated = AudioEpisode(
            itemId: selected.itemId,
            url: selected.url,
            title: "Updated episode title",
            subtitle: "Renamed feed",
            artworkURL: URL(fileURLWithPath: "/updated-artwork.png")
        )

        controller.toggle(updated)

        XCTAssertFalse(controller.isPlaying)
        XCTAssertTrue(controller.player.currentItem === originalItem)
        XCTAssertEqual(controller.position, 12)
        XCTAssertEqual(store.positions["episode"], 12000)

        controller.toggle(updated)

        XCTAssertTrue(controller.isPlaying)
        XCTAssertTrue(controller.player.currentItem === originalItem)
    }

    @MainActor
    func testTogglingEpisodeWithChangedAudioURLReplacesAudio() {
        let store = TestAudioPlaybackPositionStore()
        store.positions["episode"] = 12000
        let controller = AudioPlaybackController(positionStore: store)
        defer { controller.stop() }
        let selected = episode("episode")
        controller.toggle(selected)
        let originalItem = controller.player.currentItem
        let updated = AudioEpisode(
            itemId: selected.itemId,
            url: URL(fileURLWithPath: "/replacement-audio.mp3"),
            title: selected.title,
            subtitle: selected.subtitle,
            artworkURL: selected.artworkURL
        )

        controller.toggle(updated)

        XCTAssertTrue(controller.isPlaying)
        XCTAssertTrue(controller.player.currentItem !== originalItem)
        XCTAssertEqual(controller.episode, updated)
        XCTAssertEqual(controller.position, 12)
    }

    @MainActor
    func testSystemProgressIsAvailableWhenPreparationFinishesWhilePaused() async throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).wav")
        try AudioTestWaveFile.write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }
        let controller = AudioPlaybackController(positionStore: TestAudioPlaybackPositionStore())
        defer { controller.stop() }
        let selected = AudioEpisode(itemId: "wave", url: url, title: "Episode", subtitle: "Feed", artworkURL: nil)
        controller.toggle(selected)
        controller.pause()

        try await waitUntil { controller.canSeek }

        XCTAssertTrue(controller.canSeek)
        let infoCenter = controller.nowPlayingSession.nowPlayingInfoCenter
        let info = infoCenter.nowPlayingInfo
        XCTAssertEqual(info?[MPMediaItemPropertyTitle] as? String, "Episode")
        XCTAssertEqual(info?[MPMediaItemPropertyArtist] as? String, "Feed")
        XCTAssertEqual(info?[MPMediaItemPropertyPlaybackDuration] as? Double, 6)
        XCTAssertEqual(info?[MPNowPlayingInfoPropertyElapsedPlaybackTime] as? Double, 0)
        XCTAssertEqual((info?[MPNowPlayingInfoPropertyPlaybackRate] as? NSNumber)?.doubleValue, 0)
        XCTAssertTrue(controller.nowPlayingSession.remoteCommandCenter.changePlaybackPositionCommand.isEnabled)

        controller.seek(to: 4)
        XCTAssertEqual(
            infoCenter.nowPlayingInfo?[MPNowPlayingInfoPropertyElapsedPlaybackTime] as? Double,
            4
        )
        controller.setPlaybackSpeed(1.5)
        controller.play()
        XCTAssertEqual(
            (infoCenter.nowPlayingInfo?[MPNowPlayingInfoPropertyPlaybackRate] as? NSNumber)?.doubleValue,
            1.5
        )
        controller.pause()
        XCTAssertEqual(
            (infoCenter.nowPlayingInfo?[MPNowPlayingInfoPropertyPlaybackRate] as? NSNumber)?.doubleValue,
            0
        )
        controller.stop()
        XCTAssertNil(controller.nowPlayingSession.nowPlayingInfoCenter.nowPlayingInfo)
        XCTAssertFalse(controller.nowPlayingSession.remoteCommandCenter.changePlaybackPositionCommand.isEnabled)
    }

    @MainActor
    func testStartingAndRetryingPlaybackConfigureMediaAudioSession() throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).wav")
        try AudioTestWaveFile.write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }
        let session = AVAudioSession.sharedInstance()
        let previousCategory = session.category
        let previousMode = session.mode
        let previousOptions = session.categoryOptions
        let controller = AudioPlaybackController(positionStore: TestAudioPlaybackPositionStore())
        defer {
            controller.stop()
            try? session.setCategory(previousCategory, mode: previousMode, options: previousOptions)
        }
        let selected = AudioEpisode(itemId: "wave", url: url, title: "wave", subtitle: nil, artworkURL: nil)
        try session.setActive(false)
        try session.setCategory(.soloAmbient, mode: .default)

        controller.toggle(selected)

        XCTAssertEqual(session.category, .playback)
        XCTAssertEqual(session.mode, .spokenAudio)
        XCTAssertFalse(controller.hasFailed)

        controller.failPlayback()
        try session.setActive(false)
        try session.setCategory(.soloAmbient, mode: .default)

        controller.toggle(selected)

        XCTAssertEqual(session.category, .playback)
        XCTAssertEqual(session.mode, .spokenAudio)
        XCTAssertFalse(controller.hasFailed)
    }

    @MainActor
    func testRestoredSeekFinishesWhilePausedAndPauseDoesNotReplacePendingSeek() async throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).wav")
        try AudioTestWaveFile.write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }
        let store = TestAudioPlaybackPositionStore()
        store.positions["wave"] = 2000
        let controller = AudioPlaybackController(positionStore: store)
        defer { controller.stop() }
        controller.start(AudioEpisode(itemId: "wave", url: url, title: "wave", subtitle: nil, artworkURL: nil))
        controller.pause()

        try await waitUntil { controller.canSeek }
        XCTAssertTrue(controller.canSeek)
        XCTAssertFalse(controller.isPlaying)
        XCTAssertEqual(controller.position, 2, accuracy: 0.05)

        controller.seek(to: 4)
        controller.pause()
        XCTAssertEqual(store.positions["wave"], 4000)
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertEqual(controller.position, 4, accuracy: 0.05)
    }

    @MainActor
    func testPausingAndClosingDuringPreparationPreserveResumePosition() {
        let store = TestAudioPlaybackPositionStore()
        store.positions["episode"] = 72000
        let controller = AudioPlaybackController(positionStore: store)
        controller.start(episode("episode"))

        controller.pause()
        XCTAssertEqual(controller.position, 72)
        XCTAssertEqual(store.positions["episode"], 72000)
        XCTAssertFalse(controller.isPlaying)

        controller.stop()
        XCTAssertNil(controller.episode)
        XCTAssertEqual(store.positions["episode"], 72000)
    }

    @MainActor
    func testReplacingEpisodeSavesPreviousAndRestoresSelectedEpisode() {
        let store = TestAudioPlaybackPositionStore()
        store.positions = ["first": 15000, "second": 95000]
        let controller = AudioPlaybackController(positionStore: store)
        controller.start(episode("first"))
        controller.start(episode("second"))

        XCTAssertEqual(store.positions["first"], 15000)
        XCTAssertEqual(controller.episode?.itemId, "second")
        XCTAssertEqual(controller.position, 95)
        controller.stop()
    }

    @MainActor
    func testToggleSameEpisodePausesAndFailureCanBeRetried() {
        let store = TestAudioPlaybackPositionStore()
        store.positions["episode"] = 12000
        let controller = AudioPlaybackController(positionStore: store)
        let selected = episode("episode")
        controller.toggle(selected)
        XCTAssertTrue(controller.isPlaying)
        controller.toggle(selected)
        XCTAssertFalse(controller.isPlaying)
        controller.failPlayback()
        XCTAssertTrue(controller.hasFailed)
        controller.toggle(selected)
        XCTAssertFalse(controller.hasFailed)
        XCTAssertEqual(controller.position, 12)
        controller.stop()
    }

    @MainActor
    func testPlaybackSpeedSelectionIsBoundedAndDoesNotStartPausedPlayback() async throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).wav")
        try AudioTestWaveFile.write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }
        let controller = AudioPlaybackController(positionStore: TestAudioPlaybackPositionStore())
        defer { controller.stop() }
        controller.start(AudioEpisode(itemId: "wave", url: url, title: "wave", subtitle: nil, artworkURL: nil))

        controller.pause()
        try await waitUntil { controller.canSeek }
        XCTAssertTrue(controller.canSeek)
        XCTAssertFalse(controller.isPlaying)
        controller.setPlaybackSpeed(3.0)
        XCTAssertEqual(controller.selectedPlaybackSpeed, 1.0)

        controller.setPlaybackSpeed(1.5)
        XCTAssertEqual(controller.selectedPlaybackSpeed, 1.5)
        XCTAssertEqual(controller.player.defaultRate, 1.5)
        XCTAssertFalse(controller.isPlaying)
        XCTAssertEqual(controller.player.rate, 0)
        let info = controller.nowPlayingSession.nowPlayingInfoCenter.nowPlayingInfo
        XCTAssertEqual(
            info?[MPNowPlayingInfoPropertyDefaultPlaybackRate] as? Double,
            1.5
        )

        controller.play()
        try await waitUntil { controller.player.rate == 1.5 }
        XCTAssertEqual(controller.player.rate, 1.5, accuracy: 0.01)
        controller.setPlaybackSpeed(0.5)
        XCTAssertEqual(controller.player.rate, 0.5, accuracy: 0.01)
        controller.pause()
        XCTAssertEqual(controller.player.rate, 0)
        controller.play()
        XCTAssertEqual(controller.player.rate, 0.5, accuracy: 0.01)
    }

    @MainActor
    func testPlaybackSpeedSurvivesEpisodeReplacementStopAndRetry() async throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).wav")
        try AudioTestWaveFile.write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }
        let controller = AudioPlaybackController(positionStore: TestAudioPlaybackPositionStore())
        defer { controller.stop() }
        let first = AudioEpisode(itemId: "first", url: url, title: "first", subtitle: nil, artworkURL: nil)
        let second = AudioEpisode(itemId: "second", url: url, title: "second", subtitle: nil, artworkURL: nil)

        controller.setPlaybackSpeed(2.0)
        controller.start(first)
        try await waitUntil { controller.player.rate == 2.0 }
        XCTAssertEqual(controller.player.rate, 2.0, accuracy: 0.01)

        controller.start(second)
        XCTAssertEqual(controller.selectedPlaybackSpeed, 2.0)
        try await waitUntil { controller.player.rate == 2.0 }
        XCTAssertEqual(controller.player.rate, 2.0, accuracy: 0.01)

        controller.stop()
        XCTAssertEqual(controller.selectedPlaybackSpeed, 2.0)
        controller.toggle(second)
        XCTAssertEqual(controller.selectedPlaybackSpeed, 2.0)
        try await waitUntil { controller.player.rate == 2.0 }
        XCTAssertEqual(controller.player.rate, 2.0, accuracy: 0.01)
        controller.failPlayback()
        controller.toggle(second)
        XCTAssertEqual(controller.selectedPlaybackSpeed, 2.0)
        try await waitUntil { controller.player.rate == 2.0 }
        XCTAssertEqual(controller.player.rate, 2.0, accuracy: 0.01)
    }

    @MainActor
    func testMediaServicesResetRecreatesPlayerAndWaitsForUserToResume() async throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).wav")
        try AudioTestWaveFile.write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }
        let store = TestAudioPlaybackPositionStore()
        store.positions["wave"] = 4000
        let controller = AudioPlaybackController(positionStore: store)
        defer { controller.stop() }
        let selected = AudioEpisode(itemId: "wave", url: url, title: "wave", subtitle: nil, artworkURL: nil)
        controller.start(selected)
        try await waitUntil { controller.canSeek }
        XCTAssertTrue(controller.canSeek)
        controller.pause()
        controller.setPlaybackSpeed(1.5)
        controller.seek(to: 4)
        let oldPlayer = controller.player
        let oldSession = controller.nowPlayingSession
        let remoteTargetCount = controller.remoteTargets.count
        let systemObserverCount = controller.systemObservers.count

        NotificationCenter.default.post(name: AVAudioSession.mediaServicesWereResetNotification, object: nil)
        try await waitUntil { controller.hasFailed }

        XCTAssertTrue(controller.player !== oldPlayer)
        XCTAssertTrue(controller.nowPlayingSession !== oldSession)
        XCTAssertTrue(controller.nowPlayingSession.players.first === controller.player)
        XCTAssertNil(oldPlayer.currentItem)
        XCTAssertNil(controller.player.currentItem)
        XCTAssertEqual(controller.episode, selected)
        XCTAssertEqual(controller.position, 4, accuracy: 0.05)
        XCTAssertEqual(controller.selectedPlaybackSpeed, 1.5)
        XCTAssertEqual(store.positions["wave"], 4000)
        XCTAssertTrue(controller.hasFailed)
        XCTAssertFalse(controller.isPlaying)
        XCTAssertFalse(controller.wantsPlayback)
        XCTAssertEqual(controller.remoteTargets.count, remoteTargetCount)
        XCTAssertEqual(controller.systemObservers.count, systemObserverCount)

        let replacementPlayer = controller.player
        controller.toggle(selected)
        XCTAssertTrue(controller.player === replacementPlayer)
        XCTAssertNotNil(controller.player.currentItem)
        XCTAssertFalse(controller.hasFailed)
        XCTAssertEqual(controller.position, 4, accuracy: 0.05)
        try await waitUntil { controller.canSeek }
        XCTAssertTrue(controller.canSeek)
        XCTAssertTrue(controller.isPlaying)
        try await waitUntil { controller.player.rate == 1.5 }
        XCTAssertEqual(controller.player.rate, 1.5, accuracy: 0.01)
        XCTAssertEqual(controller.player.defaultRate, 1.5)
    }

    @MainActor
    func testSpeechPreparationStopsPodcastAndPreservesPodcastPosition() async throws {
        let podcastURL = try waveURL()
        defer { try? FileManager.default.removeItem(at: podcastURL) }
        let store = TestAudioPlaybackPositionStore()
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: store, generator: generator)
        defer { controller.stop() }
        controller.start(AudioEpisode(itemId: "article", url: podcastURL, title: "Article", subtitle: nil, artworkURL: nil))
        try await waitUntilCanSeek(controller)
        controller.seek(to: 2)

        controller.toggleSpeech(itemId: "article", title: "Article", content: "body", subtitle: nil, artworkURL: nil)

        XCTAssertNil(controller.player.currentItem)
        XCTAssertEqual(controller.episode?.kind, .speech)
        XCTAssertEqual(store.positions["article"], 2000)
        XCTAssertTrue(controller.isPreparingSpeech)
        try await generator.waitForRequestCount(1)
        generator.fail(request: 0)
        try await waitUntilFailed(controller)
    }

    @MainActor
    func testPausedSpeechPreparationLoadsAudioWithoutPlayingIt() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        controller.pause()
        try generator.emit()
        generator.complete()
        try await waitUntilCanSeek(controller)

        XCTAssertFalse(controller.isPreparingSpeech)
        XCTAssertFalse(controller.isPlaying)
        XCTAssertFalse(controller.isLoading)
        XCTAssertEqual(controller.duration, 6, accuracy: 0.05)
        XCTAssertEqual(controller.player.rate, 0)
    }

    @MainActor
    func testFirstSegmentPlaysWhileTheRestIsGenerated() async throws {
        let session = AVAudioSession.sharedInstance()
        let previous = (session.category, session.mode, session.categoryOptions)
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer {
            controller.stop()
            try? session.setCategory(previous.0, mode: previous.1, options: previous.2)
        }
        try session.setActive(false)
        try session.setCategory(.soloAmbient, mode: .default)
        listen(controller)
        XCTAssertTrue(controller.isPreparingSpeech)
        XCTAssertTrue(controller.isGeneratingSpeech)
        try await generator.waitForRequestCount(1)

        try generator.emit()
        try await waitUntil { controller.position > 0 }

        XCTAssertGreaterThan(controller.position, 0)
        XCTAssertFalse(controller.isPreparingSpeech)
        XCTAssertTrue(controller.isGeneratingSpeech)
        XCTAssertTrue(controller.isPlaying)
        XCTAssertEqual(controller.duration, 0)
        XCTAssertFalse(controller.canSeek)
        XCTAssertEqual(session.category, .playback)
    }

    @MainActor
    func testPreparedPartOfTheArticleFollowsTheTextThatHasAudio() async throws {
        let generator = TestSpeechAudioGenerator()
        let texts = [String(repeating: "a", count: 100), String(repeating: "b", count: 300)]
        let controller = AudioPlaybackController(
            positionStore: TestAudioPlaybackPositionStore(), speechGenerator: generator, speechText: { _, _ in texts }
        )
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        XCTAssertEqual(controller.preparedFraction, 0)

        try generator.emit()
        XCTAssertEqual(controller.preparedFraction, 0.25)

        listen(controller, content: "other")
        XCTAssertEqual(controller.preparedFraction, 0)
    }

    @MainActor
    func testPlaybackThatRanOutOfSegmentsContinuesWithTheNextOne() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit(seconds: 1)
        try await waitUntil { controller.position >= 1 }

        XCTAssertEqual(controller.position, 1, accuracy: 0.01)
        try await waitUntil { controller.isLoading }
        XCTAssertTrue(controller.isLoading)
        XCTAssertTrue(controller.isPlaying)
        XCTAssertFalse(controller.hasFailed)
        XCTAssertEqual(publishedRate(controller), 0)

        try generator.emit(seconds: 6)
        try await waitUntil { controller.position > 1.5 }

        XCTAssertGreaterThan(controller.position, 1.5)
        XCTAssertFalse(controller.isLoading)
        XCTAssertEqual(publishedRate(controller), 1)
    }

    @MainActor
    func testPausingDuringAWaitKeepsTheNextSegmentPaused() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit(seconds: 1)
        try await waitUntil { controller.position >= 1 }
        controller.pause()

        try generator.emit()
        try await waitForScheduledCallbacks()
        XCTAssertFalse(controller.isPlaying)
        XCTAssertEqual(controller.player.rate, 0)
        XCTAssertEqual(controller.position, 1, accuracy: 0.01)

        controller.play()
        try await waitUntil { controller.position > 1.5 }
        XCTAssertGreaterThan(controller.position, 1.5)
    }

    @MainActor
    func testSeekingReachesEverySegmentOfTheFinishedArticle() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        for _ in 0 ..< 5 {
            try generator.emit(seconds: 4)
        }
        generator.complete()
        try await waitUntilCanSeek(controller)
        XCTAssertEqual(controller.duration, 20, accuracy: 0.01)

        controller.seek(to: 18)
        XCTAssertEqual(controller.position, 18, accuracy: 0.01)
        try await waitUntil { controller.player.timeControlStatus == .playing }
        XCTAssertGreaterThanOrEqual(controller.player.currentTime().seconds, 2, "The fifth segment starts at 16 seconds")
        try await waitUntil { controller.position > 18 }
        XCTAssertGreaterThan(controller.position, 18)
        XCTAssertLessThan(controller.position, 20)

        controller.seek(to: 5)
        try await waitUntil { controller.position > 5 }
        XCTAssertGreaterThan(controller.position, 5)
        XCTAssertLessThan(controller.position, 8)
    }

    @MainActor
    func testFinishedArticleCanBeReplayed() async throws {
        let store = TestAudioPlaybackPositionStore()
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: store, generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit(seconds: 1)
        try generator.emit(seconds: 1)
        generator.complete()
        try await waitUntil { controller.canSeek && !controller.isPlaying }

        XCTAssertFalse(controller.isPlaying)
        XCTAssertEqual(controller.position, 0)
        XCTAssertEqual(try store.positions[XCTUnwrap(controller.episode).playbackId], 0)

        controller.play()
        try await waitUntil { controller.position > 0 }
        XCTAssertGreaterThan(controller.position, 0)
        XCTAssertTrue(controller.isPlaying)
        XCTAssertEqual(generator.requests.count, 1)
    }

    @MainActor
    func testSavedPositionWaitsForTheSegmentThatHoldsIt() async throws {
        let store = TestAudioPlaybackPositionStore()
        store.positions[speechPlaybackId()] = 8000
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: store, generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit()
        XCTAssertTrue(controller.isPreparingSpeech)
        XCTAssertNil(controller.player.currentItem)

        try generator.emit()

        XCTAssertFalse(controller.isPreparingSpeech)
        XCTAssertEqual(controller.position, 8, accuracy: 0.01)
        try await waitUntil { controller.position > 8 }
        XCTAssertGreaterThan(controller.position, 8)
        XCTAssertLessThan(controller.position, 10)
    }

    @MainActor
    func testSavedPositionBeyondTheFinishedAudioStartsAtTheBeginning() async throws {
        let store = TestAudioPlaybackPositionStore()
        store.positions[speechPlaybackId()] = 60000
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: store, generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit()
        generator.complete()
        try await waitUntilCanSeek(controller)

        XCTAssertLessThan(controller.position, 3)
        XCTAssertTrue(controller.isPlaying)
    }

    @MainActor
    func testPartialFailurePlaysTheAvailableAudioAndRetryContinuesFromThere() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        let firstFile = try generator.emit(seconds: 2)
        generator.fail()
        try await waitUntil { !controller.isGeneratingSpeech }
        XCTAssertFalse(controller.hasFailed)
        XCTAssertTrue(controller.isPlaying)

        try await waitUntilFailed(controller)
        XCTAssertEqual(controller.position, 2, accuracy: 0.01)
        XCTAssertFalse(controller.isPlaying)

        controller.play()
        try await generator.waitForRequestCount(2)
        XCTAssertEqual(generator.requests[1].firstIndex, 1)
        XCTAssertEqual(generator.requests[1].directory, generator.requests[0].directory)
        XCTAssertTrue(FileManager.default.fileExists(atPath: firstFile.path))
        XCTAssertTrue(controller.isPreparingSpeech)

        try generator.emit(request: 1)
        try await waitUntil { controller.position > 2 }
        XCTAssertGreaterThan(controller.position, 2)
        XCTAssertFalse(controller.hasFailed)
    }

    @MainActor
    func testRetryCompletesWhenTheRemainingTextHasNoAudio() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit(seconds: 1)
        generator.fail()
        try await waitUntilFailed(controller)
        controller.play()
        try await generator.waitForRequestCount(2)

        generator.complete(request: 1)
        try await waitUntil { !controller.isPreparingSpeech }

        XCTAssertFalse(controller.isPreparingSpeech)
        XCTAssertFalse(controller.isPlaying)
        XCTAssertFalse(controller.hasFailed)
        XCTAssertEqual(controller.position, 0)
    }

    @MainActor
    func testSeekingToTheEndFinishesTheArticle() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        // Longer than waitUntil allows, so the article cannot simply play to its end.
        try generator.emit(seconds: 60)
        generator.complete()
        try await waitUntilCanSeek(controller)

        controller.seek(to: 60)
        try await waitUntil { !controller.isPlaying }

        XCTAssertFalse(controller.isPlaying)
        XCTAssertEqual(controller.position, 0)
    }

    @MainActor
    func testRetryPreparesAgainWhenTheEmptyDirectoryWasEvicted() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        generator.fail()
        try await waitUntilFailed(controller)
        try FileManager.default.removeItem(at: generator.directories[0])

        controller.play()
        try await generator.waitForRequestCount(2)

        XCTAssertTrue(FileManager.default.fileExists(atPath: generator.requests[1].directory.path))
    }

    @MainActor
    func testFailureBeforePlaybackKeepsTheSavedPositionForRetry() async throws {
        let store = TestAudioPlaybackPositionStore()
        store.positions[speechPlaybackId()] = 8000
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: store, generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit()
        generator.fail()
        try await waitUntilFailed(controller)
        XCTAssertTrue(controller.hasFailed)
        XCTAssertFalse(controller.isPreparingSpeech)
        XCTAssertFalse(controller.isLoading)

        listen(controller)
        try await generator.waitForRequestCount(2)
        XCTAssertEqual(generator.requests[1].firstIndex, 1)
        try generator.emit(request: 1)
        try await waitUntil { controller.position > 8 }

        XCTAssertGreaterThan(controller.position, 8)
        XCTAssertLessThan(controller.position, 10)
    }

    @MainActor
    func testWaitingPlaybackIsResolvedWhenGenerationEnds() async throws {
        for succeeds in [true, false] {
            let generator = TestSpeechAudioGenerator()
            let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
            defer { controller.stop() }
            listen(controller)
            try await generator.waitForRequestCount(1)
            try generator.emit(seconds: 1)
            try await waitUntil { controller.position >= 1 }
            XCTAssertTrue(controller.isPlaying)

            if succeeds {
                generator.complete()
            } else {
                generator.fail()
            }
            try await waitUntil { !controller.isPlaying }

            XCTAssertFalse(controller.isPlaying)
            XCTAssertEqual(controller.hasFailed, !succeeds)
            XCTAssertEqual(controller.position, succeeds ? 0 : 1, accuracy: 0.01)
        }
    }

    @MainActor
    func testGenerationWithoutAnyAudioFails() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        generator.complete()
        try await waitUntilFailed(controller)

        XCTAssertFalse(controller.isPreparingSpeech)
        XCTAssertFalse(controller.isGeneratingSpeech)
    }

    @MainActor
    func testUnplayableSegmentFailsInsteadOfBeingSkipped() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit(seconds: 2)
        try generator.emitMissingFile()
        try generator.emit()
        try await waitUntilFailed(controller)

        XCTAssertFalse(controller.isPlaying)
        XCTAssertFalse(controller.isGeneratingSpeech)
        XCTAssertLessThanOrEqual(controller.position, 2)

        controller.play()
        try await generator.waitForRequestCount(2)
        XCTAssertEqual(generator.requests[1].firstIndex, 0)
        XCTAssertNotEqual(generator.requests[1].directory, generator.requests[0].directory)
    }

    @MainActor
    func testListenWhilePreparingClosesThePlayer() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        listen(controller)
        try await generator.waitForRequestCount(1)

        listen(controller)
        XCTAssertNil(controller.episode)

        try generator.emit()
        generator.complete()
        try await waitForScheduledCallbacks()
        XCTAssertNil(controller.episode)
        XCTAssertNil(controller.player.currentItem)
        XCTAssertFalse(controller.isPlaying)
        XCTAssertEqual(controller.player.rate, 0)
    }

    @MainActor
    func testMediaServicesResetDuringSpeechResumesAtThePositionAndSpeed() async throws {
        let store = TestAudioPlaybackPositionStore()
        store.positions[speechPlaybackId()] = 8000
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: store, generator: generator)
        defer { controller.stop() }
        controller.setPlaybackSpeed(1.5)
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit()
        try generator.emit()
        generator.complete()
        try await waitUntil { controller.position > 8 }
        controller.pause()
        let position = controller.position

        NotificationCenter.default.post(name: AVAudioSession.mediaServicesWereResetNotification, object: nil)
        try await waitUntilFailed(controller)
        controller.play()
        try await waitUntil { controller.player.rate == 1.5 }

        XCTAssertEqual(controller.player.rate, 1.5, accuracy: 0.01)
        XCTAssertEqual(controller.position, position, accuracy: 0.5)
        XCTAssertEqual(generator.requests.count, 1)
    }

    @MainActor
    func testFinishedPodcastCanBeReplayedAfterSpeech() async throws {
        let podcastURL = try waveURL(seconds: 1)
        defer { try? FileManager.default.removeItem(at: podcastURL) }
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit()
        controller.start(AudioEpisode(itemId: "podcast", url: podcastURL, title: "Podcast", subtitle: nil, artworkURL: nil))
        try await waitUntilCanSeek(controller)
        try await waitUntil { !controller.isPlaying }
        XCTAssertEqual(controller.position, 0)

        controller.play()
        try await waitUntil { controller.player.currentTime().seconds > 0.2 }
        XCTAssertGreaterThan(controller.player.currentTime().seconds, 0.2)
    }

    @MainActor
    func testPodcastReplacingUnfinishedSpeechSavesThePositionAndDeletesTheAudio() async throws {
        let podcastURL = try waveURL()
        defer { try? FileManager.default.removeItem(at: podcastURL) }
        let store = TestAudioPlaybackPositionStore()
        store.positions[speechPlaybackId()] = 8000
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: store, generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit()
        try generator.emit()
        try await waitUntil { controller.position > 8 }
        // The published position only follows the player once a second.
        try await waitUntil { controller.player.currentTime().seconds.truncatingRemainder(dividingBy: 1) > 0.5 }
        let heard = 6 + controller.player.currentTime().seconds

        controller.start(
            AudioEpisode(itemId: "article", url: podcastURL, title: "Article", subtitle: nil, artworkURL: nil), autoplay: false
        )

        XCTAssertGreaterThanOrEqual(try XCTUnwrap(store.positions[speechPlaybackId()]), Int64(heard * 1000) - 1)
        XCTAssertFalse(FileManager.default.fileExists(atPath: generator.directories[0].path))
        XCTAssertFalse(controller.isGeneratingSpeech)
        try await waitUntilCanSeek(controller)
    }

    @MainActor
    func testSpeechSeekPodcastSwitchAndReturnRestoresCachedAudioAndProgress() async throws {
        let podcastURL = try waveURL()
        defer { try? FileManager.default.removeItem(at: podcastURL) }
        let store = TestAudioPlaybackPositionStore()
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: store, generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        try generator.emit()
        generator.complete()
        try await waitUntilCanSeek(controller)
        controller.seek(to: 3)
        XCTAssertEqual(store.positions[speechPlaybackId()], 3000)

        let podcastEpisode = AudioEpisode(itemId: "article", url: podcastURL, title: "Article", subtitle: nil, artworkURL: nil)
        XCTAssertNotEqual(controller.episode?.playbackId, podcastEpisode.playbackId)
        controller.start(podcastEpisode, autoplay: false)
        listen(controller)

        XCTAssertEqual(generator.requests.count, 1)
        XCTAssertEqual(controller.episode?.playbackId, speechPlaybackId())
        XCTAssertEqual(controller.position, 3, accuracy: 0.05)
        XCTAssertTrue(controller.isPlaying)
        XCTAssertTrue(controller.canSeek)
        try await waitUntil { controller.position > 3 }
        XCTAssertGreaterThan(controller.position, 3)
    }

    @MainActor
    func testLateSpeechResultAfterReplacementCannotReplaceNextSource() async throws {
        let replacementURL = try waveURL()
        defer { try? FileManager.default.removeItem(at: replacementURL) }
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller)
        try await generator.waitForRequestCount(1)
        let replacement = AudioEpisode(itemId: "replacement", url: replacementURL, title: "Replacement", subtitle: nil, artworkURL: nil)
        controller.start(replacement, autoplay: false)
        try generator.emit()
        generator.complete()
        try await waitForScheduledCallbacks()
        try await waitUntilCanSeek(controller)

        XCTAssertEqual(controller.episode, replacement)
        XCTAssertEqual((controller.player.currentItem?.asset as? AVURLAsset)?.url, replacementURL)
        XCTAssertFalse(controller.isPreparingSpeech)
    }

    @MainActor
    func testMissingSpeechTitleKeepsDisplayFallbackOutOfNarration() async throws {
        let generator = TestSpeechAudioGenerator()
        var capturedTitle: String? = "unobserved"
        let controller = AudioPlaybackController(
            positionStore: TestAudioPlaybackPositionStore(),
            speechGenerator: generator,
            speechText: { title, _ in
                capturedTitle = title
                return ["Article body"]
            }
        )
        defer { controller.stop() }
        controller.toggleSpeech(
            itemId: "article", title: nil, displayTitle: "Audio episode", content: "Article body",
            subtitle: nil, artworkURL: nil
        )
        try await generator.waitForRequestCount(1)
        XCTAssertEqual(controller.episode?.title, "Audio episode")
        XCTAssertNil(capturedTitle)
        XCTAssertTrue(controller.isSpeechFor(itemId: "article", title: nil, content: "Article body"))
    }

    func testMissingAndBlankSpeechTitlesHaveDifferentContentKeys() {
        let missing = SpeechPlaybackRequest(
            itemId: "article", title: nil, displayTitle: "Audio episode", content: "body",
            subtitle: nil, artworkURL: nil
        )
        let blank = SpeechPlaybackRequest(
            itemId: "article", title: "", displayTitle: "Audio episode", content: "body",
            subtitle: nil, artworkURL: nil
        )
        XCTAssertNotEqual(missing.episode.playbackId, blank.episode.playbackId)
        XCTAssertNil(missing.title)
        XCTAssertEqual(blank.title, "")
    }

    @MainActor
    func testChangedLanguageOrContentReplacesTheNarration() async throws {
        let generator = TestSpeechAudioGenerator()
        let controller = speechController(store: TestAudioPlaybackPositionStore(), generator: generator)
        defer { controller.stop() }
        listen(controller, languageTag: "it-IT")
        try await generator.waitForRequestCount(1)
        try generator.emit()
        generator.complete()
        try await waitUntilCanSeek(controller)
        var playbackIds = [controller.episode?.playbackId]

        for (content, languageTag) in [("body", "en-US"), ("changed body", "en-US")] {
            listen(controller, content: content, languageTag: languageTag)
            let request = playbackIds.count
            try await generator.waitForRequestCount(request + 1)
            XCTAssertFalse(playbackIds.contains(controller.episode?.playbackId))
            XCTAssertEqual(generator.requests[request].languageTag, languageTag)
            XCTAssertEqual(generator.requests[request].texts, [content])
            XCTAssertFalse(FileManager.default.fileExists(atPath: generator.directories[request - 1].path))
            playbackIds.append(controller.episode?.playbackId)
        }
        XCTAssertEqual(generator.requests[0].languageTag, "it-IT")
        try generator.emit(request: 1)
        XCTAssertTrue(controller.isPreparingSpeech, "A late segment of a replaced narration must not play")
        XCTAssertFalse(controller.isSpeechFor(itemId: "article", title: "Article", content: "body", languageTag: "it-IT"))
    }

    @MainActor
    private func listen(_ controller: AudioPlaybackController, content: String = "body", languageTag: String? = nil) {
        controller.toggleSpeech(
            itemId: "article", title: "Article", content: content, subtitle: nil, artworkURL: nil, languageTag: languageTag
        )
    }

    private func speechPlaybackId() -> String {
        SpeechPlaybackRequest(itemId: "article", title: "Article", content: "body", subtitle: nil, artworkURL: nil)
            .episode.playbackId
    }

    @MainActor
    private func publishedRate(_ controller: AudioPlaybackController) -> Double? {
        let info = controller.nowPlayingSession.nowPlayingInfoCenter.nowPlayingInfo
        return (info?[MPNowPlayingInfoPropertyPlaybackRate] as? NSNumber)?.doubleValue
    }

    @MainActor
    private func speechController(store: TestAudioPlaybackPositionStore, generator: TestSpeechAudioGenerator) -> AudioPlaybackController {
        AudioPlaybackController(
            positionStore: store,
            speechGenerator: generator,
            speechText: { _, content in [content] }
        )
    }

    @MainActor
    private func waitUntilCanSeek(_ controller: AudioPlaybackController) async throws {
        try await waitUntil { controller.canSeek }
        if !controller.canSeek {
            XCTFail("Timed out waiting for prepared audio to become seekable")
        }
    }

    @MainActor
    private func waitUntilFailed(_ controller: AudioPlaybackController) async throws {
        try await waitUntil { controller.hasFailed }
        if !controller.hasFailed {
            XCTFail("Timed out waiting for speech generation failure")
        }
    }

    /// Simulator media loading is much slower on loaded CI runners, so wait on a deadline rather than a fixed count.
    @MainActor
    private func waitUntil(timeout: Duration = .seconds(20), _ condition: () -> Bool) async throws {
        let deadline = ContinuousClock.now + timeout
        while !condition(), ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }
    }

    @MainActor
    private func waitForScheduledCallbacks() async throws {
        for _ in 0 ..< 50 {
            try await Task.sleep(for: .milliseconds(10))
        }
    }

    private func waveURL(seconds: Double = 6) throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).wav")
        try AudioTestWaveFile.write(to: url, seconds: seconds)
        return url
    }

    private func episode(_ itemId: String) -> AudioEpisode {
        AudioEpisode(
            itemId: itemId,
            url: URL(fileURLWithPath: "/missing-feedflow-test-audio.mp3"),
            title: itemId,
            subtitle: nil,
            artworkURL: nil
        )
    }
}
