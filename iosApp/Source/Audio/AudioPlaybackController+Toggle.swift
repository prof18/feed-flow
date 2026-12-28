import Foundation

extension AudioPlaybackController {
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
        startSpeech(request)
    }
}
