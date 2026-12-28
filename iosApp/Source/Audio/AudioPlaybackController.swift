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
    private var isPreparing = false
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
    @ObservationIgnored private var statusObserver: NSKeyValueObservation?
    @ObservationIgnored private var durationObserver: NSKeyValueObservation?
    @ObservationIgnored private var playbackObserver: NSKeyValueObservation?
    // Safe: only changed on the main actor, and deinit has exclusive access.
    @ObservationIgnored private nonisolated(unsafe) var timeObserver: Any?
    // Safe: only changed on the main actor, and deinit has exclusive access.
    @ObservationIgnored private nonisolated(unsafe) var itemObservers: [NSObjectProtocol] = []
    @ObservationIgnored private var lastSavedAt = 0.0
    @ObservationIgnored private var isSeeking = false
    @ObservationIgnored private var seekID = UUID()
    @ObservationIgnored private var hasEnded = false

    @ObservationIgnored private let speechGenerator: SpeechAudioGenerating
    @ObservationIgnored private let speechText: (String?, String) async throws -> [String]
    @ObservationIgnored private var speechTask: Task<Void, Never>?
    @ObservationIgnored private var speechGeneration = UUID()
    @ObservationIgnored private var speechRequest: SpeechPlaybackRequest?
    @ObservationIgnored private var speechTrack: SpeechTrack?
    @ObservationIgnored private var speechItems: [QueuedSpeechItem] = []
    /// The next segment of the track that enters the player's queue.
    @ObservationIgnored private var nextSpeechSegment = 0
    /// Where the first queued segment starts, once it is ready.
    @ObservationIgnored private var speechItemStart = 0.0

    init(
        positionStore: AudioPlaybackPositionStore,
        player: AVQueuePlayer = AVQueuePlayer(),
        speechGenerator: SpeechAudioGenerating? = nil,
        speechText: @escaping (String?, String) async throws -> [String] = { _, _ in
            throw SpeechAudioGenerationError.synthesisFailed
        }
    ) {
        self.speechGenerator = speechGenerator ?? SpeechAudioGenerator()
        self.speechText = speechText
        self.positionStore = positionStore
        self.player = player
        nowPlayingSession = MPNowPlayingSession(players: [player])
        configureSystemControls()
        installPlayerObservers()
    }

    private func installPlayerObservers() {
        let observedPlayer = player
        playbackObserver = observedPlayer.observe(
            \.timeControlStatus, options: [.new]
        ) { [weak self, weak observedPlayer] _, _ in
            Task { @MainActor in
                guard let self, let observedPlayer, self.player === observedPlayer else { return }
                self.updatePlaybackState()
            }
        }
        timeObserver = observedPlayer.addPeriodicTimeObserver(
            forInterval: CMTime(seconds: 1, preferredTimescale: 600), queue: .main
        ) { [weak self, weak observedPlayer] _ in
            Task { @MainActor in
                guard let self, let observedPlayer, self.player === observedPlayer else { return }
                self.updateProgress()
            }
        }
    }

    deinit {
        if let timeObserver {
            player.removeTimeObserver(timeObserver)
        }
        itemObservers.forEach(NotificationCenter.default.removeObserver)
        systemObservers.forEach(NotificationCenter.default.removeObserver)
        remoteTargets.forEach { command, target in command.removeTarget(target) }
        artworkTask?.cancel()
    }

    func toggle(_ newEpisode: AudioEpisode) {
        if episode?.playbackId == newEpisode.playbackId, episode?.url == newEpisode.url, !hasFailed {
            togglePlayback()
        } else {
            start(newEpisode)
        }
    }

    func togglePlayback() {
        if isPlaying {
            pause()
        } else {
            play()
        }
    }

    func start(_ newEpisode: AudioEpisode, autoplay: Bool = true) {
        cancelSpeechPreparation()
        pause()
        clearItemObservers()
        player.removeAllItems()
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
        statusObserver = item.observe(\.status, options: [.initial, .new]) { [weak self, weak item] _, _ in
            Task { @MainActor in
                guard let self, let item, self.player.currentItem === item else { return }
                self.itemStatusChanged(item)
            }
        }
        durationObserver = item.observe(\.duration, options: [.initial, .new]) { [weak self, weak item] _, _ in
            Task { @MainActor in
                guard let self, let item, self.player.currentItem === item else { return }
                self.duration = AudioPlaybackProgress.seconds(item.duration.seconds)
                self.updateNowPlaying()
            }
        }
        observeItem(item)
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
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .spokenAudio)
            try session.setActive(true)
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
        clearItemObservers()
        player.removeAllItems()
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
        clearItemObservers()
        player.removeAllItems()
        removePlayerObservers()
        player = AVQueuePlayer()
        nowPlayingSession.nowPlayingInfoCenter.nowPlayingInfo = nil
        nowPlayingSession = MPNowPlayingSession(players: [player])
        reconfigureRemoteCommands()
        installPlayerObservers()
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

    private func observeItem(_ item: AVPlayerItem) {
        let center = NotificationCenter.default
        itemObservers.append(center.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main
        ) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.player.currentItem === item else { return }
                self.finishPlayback()
                self.player.seek(to: .zero)
            }
        })
        itemObservers.append(center.addObserver(
            forName: .AVPlayerItemFailedToPlayToEndTime, object: item, queue: .main
        ) { [weak self] _ in
            Task { @MainActor in
                guard let self, self.player.currentItem === item else { return }
                self.failPlayback()
            }
        })
    }

    private func finishPlayback() {
        pause()
        hasEnded = true
        position = 0
        savePosition()
        updateNowPlaying()
    }

    private func clearItemObservers() {
        speechItems.removeAll()
        statusObserver = nil
        durationObserver = nil
        itemObservers.forEach(NotificationCenter.default.removeObserver)
        itemObservers.removeAll()
    }

    private func updateProgress() {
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

    /// The position in the whole episode, or nil while the player has no audio that is ready.
    private var playerPosition: Double? {
        guard let item = player.currentItem, item.status == .readyToPlay else { return nil }
        let itemPosition = AudioPlaybackProgress.seconds(player.currentTime().seconds)
        guard episode?.kind == .speech else { return itemPosition }
        guard let speechTrack, let queued = speechItems.first(where: { $0.item === item }) else { return nil }
        return speechTrack.start(of: queued.segment) + itemPosition
    }

    private func updatePlaybackState() {
        if isPreparingSpeech {
            return
        }
        isPlaying = wantsPlayback && !hasFailed
        isLoading = isPlaying && player.timeControlStatus != .playing
        updateNowPlaying()
    }

    private func beginPlaybackIfReady() {
        guard wantsPlayback, !isPreparing else { return }
        if episode?.kind == .speech {
            guard !isSeeking, !speechItems.isEmpty else { return }
        } else {
            guard player.currentItem?.status == .readyToPlay else { return }
        }
        player.defaultRate = Float(selectedPlaybackSpeed)
        player.play()
    }
}

extension AudioPlaybackController {
    private func removePlayerObservers() {
        playbackObserver = nil
        if let timeObserver {
            player.removeTimeObserver(timeObserver)
            self.timeObserver = nil
        }
    }
}

extension AudioPlaybackController {
    func isSpeechFor(itemId: String?, title: String?, content: String?, languageTag: String? = nil) -> Bool {
        episode?.kind == .speech && speechRequest?.episode.itemId == itemId &&
            speechRequest?.title == title && speechRequest?.content == content &&
            speechRequest?.languageTag == languageTag
    }

    func toggleSpeech(
        itemId: String,
        title: String?,
        displayTitle: String? = nil,
        content: String,
        subtitle: String?,
        artworkURL: URL?,
        languageTag: String? = nil
    ) {
        let request = SpeechPlaybackRequest(
            itemId: itemId,
            title: title,
            displayTitle: displayTitle,
            content: content,
            subtitle: subtitle,
            artworkURL: artworkURL,
            languageTag: languageTag
        )
        if episode?.playbackId == request.episode.playbackId {
            if isPreparingSpeech {
                stop()
            } else {
                togglePlayback()
            }
            return
        }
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
        clearItemObservers()
        player.removeAllItems()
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

    /// Synthesises every text the track still misses, creating the track first when there is none.
    private func generateSpeech(_ request: SpeechPlaybackRequest) {
        isGeneratingSpeech = true
        let generation = speechGeneration
        speechTask = Task { [weak self] in
            guard let self else { return }
            do {
                guard let track = try await self.currentOrNewTrack(for: request, generation: generation) else { return }
                try await self.speechGenerator.generateSegments(
                    SpeechGenerationRequest(
                        texts: track.texts,
                        languageTag: request.languageTag,
                        directory: track.directory,
                        firstIndex: track.nextIndex
                    )
                ) { segment in
                    guard self.speechGeneration == generation else { return }
                    self.addSpeechSegment(segment)
                }
                guard self.speechGeneration == generation else { return }
                self.finishSpeechGeneration()
            } catch {
                guard self.speechGeneration == generation else { return }
                self.isGeneratingSpeech = false
                if self.isPreparingSpeech {
                    self.failPlayback()
                } else {
                    self.settleSpeechQueue()
                }
            }
        }
    }

    private func currentOrNewTrack(for request: SpeechPlaybackRequest, generation: UUID) async throws -> SpeechTrack? {
        if let speechTrack {
            return speechTrack
        }
        let texts = try await speechText(request.title, request.content)
        guard speechGeneration == generation else { return nil }
        let track = try SpeechTrack(
            playbackId: request.episode.playbackId,
            directory: speechGenerator.createOutputDirectory(),
            texts: texts
        )
        speechTrack = track
        return track
    }

    private func addSpeechSegment(_ segment: SpeechAudioSegment) {
        speechTrack?.segments.append(segment)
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
        self.speechTrack?.isComplete = true
        isGeneratingSpeech = false
        duration = speechTrack.duration
        // After a retry, every segment may already have been heard.
        if isPreparingSpeech, nextSpeechSegment < speechTrack.segments.count {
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
        clearItemObservers()
        player.removeAllItems()
        player.actionAtItemEnd = .advance
        isPreparingSpeech = false
        hasFailed = false
        hasEnded = false
        isSeeking = true
        position = target
        (nextSpeechSegment, speechItemStart) = speechTrack.locate(target)
        fillSpeechQueue()
        if wantsPlayback {
            play()
        } else {
            updatePlaybackState()
        }
    }

    /// Keeps a few segments queued, because every queued item can start loading.
    private func fillSpeechQueue() {
        guard let speechTrack else { return }
        let wasEmpty = speechItems.isEmpty
        while speechItems.count < 3, nextSpeechSegment < speechTrack.segments.count {
            let queued = QueuedSpeechItem(
                url: speechTrack.segments[nextSpeechSegment].url, segment: nextSpeechSegment
            ) { [weak self] queued, event in
                self?.handle(event, of: queued)
            }
            speechItems.append(queued)
            player.insert(queued.item, after: nil)
            nextSpeechSegment += 1
        }
        if wasEmpty {
            beginPlaybackIfReady()
        }
    }

    private func handle(_ event: QueuedSpeechItem.Event, of queued: QueuedSpeechItem) {
        // Events can arrive after the queue was replaced, and an ended item leaves the player before its event.
        guard !hasFailed, let index = speechItems.firstIndex(where: { $0 === queued }), let speechTrack else { return }
        switch event {
        case .ready:
            if index == 0, isSeeking {
                seekFirstSpeechItem(queued)
            }
        case .failed:
            failPlayback()
        case .ended:
            speechItems.remove(at: index)
            position = max(position, speechTrack.start(of: queued.segment + 1))
            fillSpeechQueue()
            settleSpeechQueue()
        }
    }

    /// An item accepts a seek with a completion handler only once it is ready.
    private func seekFirstSpeechItem(_ queued: QueuedSpeechItem) {
        let start = CMTime(seconds: speechItemStart, preferredTimescale: 600)
        queued.item.seek(to: start) { [weak self, weak queued] finished in
            Task { @MainActor in
                guard let self, let queued, finished, self.speechItems.first === queued else { return }
                self.isSeeking = false
                self.beginPlaybackIfReady()
                self.updateNowPlaying()
            }
        }
    }

    /// Decides what a queue that ran out of segments means. No player event follows the end of generation.
    private func settleSpeechQueue() {
        guard speechItems.isEmpty, let speechTrack else { return }
        if speechTrack.isComplete {
            finishPlayback()
        } else if isGeneratingSpeech {
            updatePlaybackState()
        } else {
            failPlayback()
        }
    }

    private func cancelSpeechPreparation() {
        speechGeneration = UUID()
        speechTask?.cancel()
        speechTask = nil
        isPreparingSpeech = false
        isGeneratingSpeech = false
    }

    private func deleteSpeechTrack() {
        if let speechTrack {
            try? FileManager.default.removeItem(at: speechTrack.directory)
        }
        speechTrack = nil
        nextSpeechSegment = 0
    }
}
