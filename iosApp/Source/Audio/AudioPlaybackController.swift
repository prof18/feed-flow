import AVFoundation
import Foundation
import MediaPlayer
import Observation
import UIKit

@Observable
@MainActor
final class AudioPlaybackController {
    static let supportedPlaybackSpeeds = [0.5, 1.0, 1.5, 2.0]

    private(set) var episode: AudioEpisode?
    private(set) var isPlaying = false
    private(set) var isLoading = false
    /// True until the speech of the article starts to play.
    private(set) var isPreparingSpeech = false
    /// True until every segment exists. The length of the article is unknown until then.
    private(set) var isGeneratingSpeech = false
    /// How much of the article text has audio, from 0 to 1.
    private(set) var preparedFraction = 0.0
    private(set) var hasFailed = false
    private(set) var position = 0.0
    private(set) var duration = 0.0
    private(set) var selectedPlaybackSpeed = 1.0
    private(set) var isPreparing = false
    var canSeek: Bool {
        episode != nil && !isPreparingSpeech && !isGeneratingSpeech && !isPreparing && duration > 0 && !hasFailed
    }

    @ObservationIgnored private(set) var player: AVQueuePlayer
    @ObservationIgnored private(set) var nowPlayingSession: MPNowPlayingSession
    @ObservationIgnored let positionStore: AudioPlaybackPositionStore
    @ObservationIgnored var wantsPlayback = false
    @ObservationIgnored var resumeAfterInterruption = false
    // Safe: only changed on the main actor, and deinit has exclusive access.
    @ObservationIgnored nonisolated(unsafe) var systemObservers: [NSObjectProtocol] = []
    // Safe: only changed on the main actor, and deinit has exclusive access.
    @ObservationIgnored nonisolated(unsafe) var remoteTargets: [(MPRemoteCommand, Any)] = []
    @ObservationIgnored var artwork: MPMediaItemArtwork?
    @ObservationIgnored var artworkTask: Task<Void, Never>?
    @ObservationIgnored private var playerObserver: PlayerStateObserver?
    @ObservationIgnored private var itemObserver: PlayerItemObserver?
    @ObservationIgnored private var lastSavedAt = 0.0
    @ObservationIgnored private(set) var isSeeking = false
    @ObservationIgnored private var seekID = UUID()
    @ObservationIgnored private var hasEnded = false

    @ObservationIgnored let speechBuilder: SpeechTrackBuilder
    @ObservationIgnored let speechQueue = SpeechItemQueue()
    @ObservationIgnored private(set) var speechRequest: SpeechPlaybackRequest?

    init(
        positionStore: AudioPlaybackPositionStore,
        player: AVQueuePlayer = AVQueuePlayer(),
        speechGenerator: SpeechAudioGenerating? = nil,
        speechText: @escaping (String?, String) async throws -> [String] = { _, _ in
            throw SpeechAudioGenerationError.synthesisFailed
        }
    ) {
        speechBuilder = SpeechTrackBuilder(generator: speechGenerator ?? SpeechAudioGenerator(), text: speechText)
        self.positionStore = positionStore
        self.player = player
        nowPlayingSession = MPNowPlayingSession(players: [player])
        configureSystemControls()
        playerObserver = makePlayerObserver()
    }

    deinit {
        systemObservers.forEach(NotificationCenter.default.removeObserver)
        remoteTargets.forEach { command, target in command.removeTarget(target) }
        artworkTask?.cancel()
    }

    func start(_ newEpisode: AudioEpisode, autoplay: Bool = true) {
        cancelSpeechPreparation()
        pause()
        clearQueue()
        if speechTrack?.isComplete == false {
            deleteSpeechTrack()
        }
        artworkTask?.cancel()
        artwork = nil
        episode = newEpisode
        hasFailed = false
        duration = 0
        position = Double(max(0, positionStore.position(for: newEpisode.playbackId))) / 1_000
        lastSavedAt = position
        wantsPlayback = autoplay
        isPlaying = autoplay
        isLoading = autoplay
        isPreparing = true
        isSeeking = false
        hasEnded = false
        let item = AVPlayerItem(url: newEpisode.url)
        item.audioTimePitchAlgorithm = .spectral
        // A finished podcast stays in the queue, so it can be replayed.
        player.actionAtItemEnd = .pause
        player.replaceCurrentItem(with: item)
        itemObserver = PlayerItemObserver(item: item) { [weak self] observedItem, event in
            guard let self, self.player.currentItem === observedItem else { return }
            self.handle(event, of: observedItem)
        }
        loadArtwork(for: newEpisode)
        if autoplay {
            play()
        }
    }

    func play() {
        guard let episode else { return }
        if isPreparingSpeech {
            wantsPlayback = true
            isPlaying = true
            return
        }
        if hasFailed {
            if episode.kind == .speech, let speechRequest {
                retrySpeech(speechRequest)
            } else {
                start(episode)
            }
            return
        }
        if hasEnded, episode.kind == .speech {
            wantsPlayback = true
            loadSpeechQueue(at: 0)
            return
        }
        do {
            try activateAudioSession()
            wantsPlayback = true
            if hasEnded {
                hasEnded = false
                player.seek(to: .zero)
            }
            beginPlaybackIfReady()
            updatePlaybackState()
            nowPlayingSession.becomeActiveIfPossible { _ in }
        } catch {
            failPlayback()
        }
    }

    func setPlaybackSpeed(_ speed: Double) {
        guard Self.supportedPlaybackSpeeds.contains(speed) else { return }
        selectedPlaybackSpeed = speed
        player.defaultRate = Float(speed)
        let isSpeechSeeking = episode?.kind == .speech && isSeeking
        if wantsPlayback, !isPreparing, !isSpeechSeeking, !hasFailed, player.currentItem?.status == .readyToPlay {
            player.rate = Float(speed)
        }
        updateNowPlaying()
    }

    func pause() {
        wantsPlayback = false
        resumeAfterInterruption = false
        player.pause()
        if !isPreparing, !isSeeking, !hasEnded, let playerPosition {
            position = playerPosition
        }
        isPlaying = false
        isLoading = isPreparingSpeech
        savePosition()
        updateNowPlaying()
    }

    func stop() {
        cancelSpeechPreparation()
        pause()
        clearQueue()
        artworkTask?.cancel()
        artwork = nil
        episode = nil
        position = 0
        duration = 0
        hasFailed = false
        nowPlayingSession.nowPlayingInfoCenter.nowPlayingInfo = nil
        updateRemoteCommandAvailability()
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        deleteSpeechTrack()
        speechRequest = nil
    }

    func seek(to value: Double) {
        guard canSeek else { return }
        let target = AudioPlaybackProgress.seekPosition(value, duration: duration)
        if episode?.kind == .speech {
            loadSpeechQueue(at: target)
            savePosition()
            return
        }
        hasEnded = false
        isSeeking = true
        let requestID = UUID()
        seekID = requestID
        position = target
        savePosition()
        updateNowPlaying()
        let currentItem = player.currentItem
        player.seek(to: CMTime(seconds: target, preferredTimescale: 600)) { [weak self] finished in
            Task { @MainActor in
                guard let self, self.player.currentItem === currentItem, self.seekID == requestID else { return }
                self.isSeeking = false
                guard finished else { return }
                self.updateNowPlaying()
            }
        }
    }

    func savePosition() {
        guard let episode else { return }
        positionStore.save(
            itemId: episode.playbackId,
            positionMs: AudioPlaybackProgress.milliseconds(position),
            durationMs: AudioPlaybackProgress.milliseconds(duration)
        )
        lastSavedAt = position
    }

    func failPlayback() {
        cancelSpeechPreparation()
        pause()
        hasFailed = true
        updateNowPlaying()
    }

    func resetAfterMediaServicesLoss() {
        cancelSpeechPreparation()
        wantsPlayback = false
        resumeAfterInterruption = false
        player.pause()
        isPlaying = false
        isLoading = false
        savePosition()
        hasFailed = true
        isPreparing = false
        isSeeking = false
        seekID = UUID()
        clearQueue()
        playerObserver = nil
        player = AVQueuePlayer()
        nowPlayingSession.nowPlayingInfoCenter.nowPlayingInfo = nil
        nowPlayingSession = MPNowPlayingSession(players: [player])
        reconfigureRemoteCommands()
        playerObserver = makePlayerObserver()
        updateNowPlaying()
    }
}

extension AudioPlaybackController {
    private func itemStatusChanged(_ item: AVPlayerItem) {
        switch item.status {
        case .readyToPlay:
            duration = AudioPlaybackProgress.seconds(item.duration.seconds)
            let target = AudioPlaybackProgress.seekPosition(position, duration: duration)
            position = target
            item.seek(to: CMTime(seconds: target, preferredTimescale: 600)) { [weak self, weak item] finished in
                Task { @MainActor in
                    guard let self, let item, finished, self.player.currentItem === item else { return }
                    self.isPreparing = false
                    if self.wantsPlayback {
                        self.beginPlaybackIfReady()
                    }
                    self.updateNowPlaying()
                }
            }
        case .failed:
            failPlayback()
        default:
            break
        }
    }

    private func handle(_ event: PlayerItemObserver.Event, of item: AVPlayerItem) {
        switch event {
        case .statusChanged:
            itemStatusChanged(item)
        case .durationChanged:
            duration = AudioPlaybackProgress.seconds(item.duration.seconds)
            updateNowPlaying()
        case .ended:
            finishPlayback()
            player.seek(to: .zero)
        case .failed:
            failPlayback()
        }
    }

    func finishPlayback() {
        pause()
        hasEnded = true
        position = 0
        savePosition()
        updateNowPlaying()
    }

    /// Empties the player's queue and stops observing its items.
    private func clearQueue() {
        speechQueue.removeAll()
        itemObserver = nil
        player.removeAllItems()
    }

    func updateProgress() {
        guard !isPreparingSpeech, !isPreparing, !isSeeking, !hasEnded, let playerPosition else { return }
        position = playerPosition
        if episode?.kind != .speech, let item = player.currentItem {
            duration = AudioPlaybackProgress.seconds(item.duration.seconds)
        }
        if abs(position - lastSavedAt) >= 5 {
            savePosition()
        }
        updateNowPlaying()
    }

    func updatePlaybackState() {
        if isPreparingSpeech {
            return
        }
        isPlaying = wantsPlayback && !hasFailed
        isLoading = isPlaying && player.timeControlStatus != .playing
        updateNowPlaying()
    }
}

extension AudioPlaybackController {
    /// Reads the article aloud from its saved position, reusing the audio of a track that is already complete.
    func startSpeech(_ request: SpeechPlaybackRequest) {
        speechRequest = request
        if let speechTrack, speechTrack.playbackId == request.episode.playbackId,
           speechTrack.isComplete, speechTrack.hasAllFiles {
            selectSpeech(request)
            duration = speechTrack.duration
            loadSpeechQueue(at: position < speechTrack.duration ? position : 0)
        } else {
            prepareSpeech(request)
        }
    }

    /// Replaces the current episode with the article, without any audio yet.
    private func selectSpeech(_ request: SpeechPlaybackRequest) {
        cancelSpeechPreparation()
        pause()
        clearQueue()
        artworkTask?.cancel()
        artwork = nil
        episode = request.episode
        position = Double(max(0, positionStore.position(for: request.episode.playbackId))) / 1_000
        lastSavedAt = position
        duration = 0
        preparedFraction = 0
        hasFailed = false
        hasEnded = false
        isPreparing = false
        isSeeking = false
        wantsPlayback = true
        isPlaying = true
        isLoading = true
        loadArtwork(for: request.episode)
    }

    private func prepareSpeech(_ request: SpeechPlaybackRequest) {
        selectSpeech(request)
        deleteSpeechTrack()
        isPreparingSpeech = true
        generateSpeech(request)
        updateNowPlaying()
    }

    /// Every failure leaves `position` at the point where Retry continues.
    private func retrySpeech(_ request: SpeechPlaybackRequest) {
        guard let speechTrack, speechTrack.playbackId == request.episode.playbackId, speechTrack.hasAllFiles else {
            prepareSpeech(request)
            return
        }
        hasFailed = false
        wantsPlayback = true
        isPlaying = true
        isLoading = true
        if position < speechTrack.duration {
            loadSpeechQueue(at: position)
        } else if speechTrack.isComplete {
            loadSpeechQueue(at: 0)
        } else {
            isPreparingSpeech = true
        }
        if !speechTrack.isComplete, !hasFailed {
            generateSpeech(request)
        }
        updateNowPlaying()
    }

    private func generateSpeech(_ request: SpeechPlaybackRequest) {
        isGeneratingSpeech = true
        // The generation task holds the controller until it ends.
        speechBuilder.generate(request) { event in
            switch event {
            case .segmentAdded:
                self.addSpeechSegment()
            case .finished:
                self.finishSpeechGeneration()
            case .failed:
                self.isGeneratingSpeech = false
                if self.isPreparingSpeech {
                    self.failPlayback()
                } else {
                    self.settleSpeechQueue()
                }
            }
        }
    }

    private func addSpeechSegment() {
        guard let speechTrack else { return }
        preparedFraction = speechTrack.preparedFraction
        if !isPreparingSpeech {
            fillSpeechQueue()
        } else if speechTrack.duration > position {
            loadSpeechQueue(at: position)
        }
    }

    private func finishSpeechGeneration() {
        guard let speechTrack, !speechTrack.segments.isEmpty else {
            failPlayback()
            return
        }
        speechBuilder.markComplete()
        isGeneratingSpeech = false
        duration = speechTrack.duration
        // After a retry, every segment may already have been heard.
        if isPreparingSpeech, speechQueue.nextSegment < speechTrack.segments.count {
            loadSpeechQueue(at: 0)
        } else {
            isPreparingSpeech = false
            settleSpeechQueue()
        }
        updateNowPlaying()
    }

    /// Restarts the player's queue at a position of the article.
    private func loadSpeechQueue(at target: Double) {
        guard let speechTrack else { return }
        player.pause()
        clearQueue()
        player.actionAtItemEnd = .advance
        isPreparingSpeech = false
        hasFailed = false
        hasEnded = false
        isSeeking = true
        position = target
        speechQueue.restart(at: speechTrack.locate(target))
        fillSpeechQueue()
        if wantsPlayback {
            play()
        } else {
            updatePlaybackState()
        }
    }

    func handle(_ event: QueuedSpeechItem.Event, of queued: QueuedSpeechItem) {
        // Events can arrive after the queue was replaced, and an ended item leaves the player before its event.
        guard !hasFailed, let index = speechQueue.index(of: queued), let speechTrack else { return }
        switch event {
        case .ready:
            if index == 0, isSeeking {
                speechQueue.seekFirst(queued) { [weak self] in
                    guard let self else { return }
                    self.isSeeking = false
                    self.beginPlaybackIfReady()
                    self.updateNowPlaying()
                }
            }
        case .failed:
            failPlayback()
        case .ended:
            speechQueue.remove(at: index)
            position = max(position, speechTrack.start(of: queued.segment + 1))
            fillSpeechQueue()
            settleSpeechQueue()
        }
    }

    private func cancelSpeechPreparation() {
        speechBuilder.cancel()
        isPreparingSpeech = false
        isGeneratingSpeech = false
    }
}
