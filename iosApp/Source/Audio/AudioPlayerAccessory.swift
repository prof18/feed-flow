import SwiftUI

struct AudioPlayerAccessory: View {
    @Environment(AudioPlaybackController.self)
    private var playback
    @State private var expanded = false
    @State private var scrubPosition = 0.0
    @State private var isScrubbing = false
    let openExternal: (URL) -> Void
    var onOpenEpisode: ((AudioEpisode) -> Void)?

    var body: some View {
        if let episode = playback.episode {
            surface(episode: episode)
                .padding(.horizontal, 16)
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.player)
                .onAppear {
                    expanded = false
                    isScrubbing = false
                }
                .onChange(of: episode) { _, _ in
                    isScrubbing = false
                }
        }
    }

    @ViewBuilder
    private func surface(episode: AudioEpisode) -> some View {
        if #available(iOS 26, *) {
            GlassEffectContainer {
                controls(episode: episode)
                    .glassEffect(.regular, in: .rect(cornerRadius: 26))
            }
        } else {
            controls(episode: episode)
                .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 26))
        }
    }

    private func controls(episode: AudioEpisode) -> some View {
        VStack(spacing: 0) {
            header(episode: episode)
            if expanded {
                expandedControls(episode: episode)
            } else {
                let isReady = hasKnownDuration(episode)
                progressLine(
                    fraction: isReady ? progress : playback.preparedFraction,
                    color: .accentColor.opacity(isReady ? 1 : 0.35)
                )
                .frame(height: 2).padding(.top, 3).accessibilityHidden(true)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    private func progressLine(fraction: Double, color: Color) -> some View {
        GeometryReader { geometry in
            Capsule().fill(.secondary.opacity(0.18)).overlay(alignment: .leading) {
                Capsule().fill(color).frame(width: geometry.size.width * fraction)
            }
        }
    }

    private func header(episode: AudioEpisode) -> some View {
        HStack(spacing: 10) {
            Button {
                if let onOpenEpisode {
                    onOpenEpisode(episode)
                } else {
                    withAnimation(.smooth) { expanded.toggle() }
                }
            } label: {
                HStack(spacing: 10) {
                    AudioEpisodeArtwork(url: episode.artworkURL)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(episode.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                        if playback.hasFailed {
                            Text(episode.kind == .speech
                                ? feedFlowStrings.readerModeTtsError : feedFlowStrings.audioPlaybackFailed)
                                .font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        } else if episode.kind == .speech, playback.isPreparingSpeech {
                            Text(feedFlowStrings.readerModeTtsPreparing)
                                .font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        } else if let subtitle = episode.subtitle {
                            Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        }
                    }.frame(maxWidth: .infinity, alignment: .leading)
                }.contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(episode.title)
            .accessibilityHint(onOpenEpisode != nil ? feedFlowStrings.audioReturnToEpisode : "")
            .accessibilityIdentifier(onOpenEpisode != nil
                ? AudioPlayerAccessibilityIdentifiers.dockReturnToEpisode : AudioPlayerAccessibilityIdentifiers.expand)

            if playback.isPreparingSpeech {
                SpeechPreparationIndicator()
            } else {
                playPauseButton
            }

            if episode.kind == .speech, playback.hasFailed {
                Button(feedFlowStrings.retryButton) { playback.togglePlayback() }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.retrySpeech)
            }

            closeButton
        }
    }

    private var playPauseButton: some View {
        Button { playback.togglePlayback() } label: {
            ZStack {
                if playback.isLoading {
                    ProgressView().accessibilityLabel(feedFlowStrings.audioLoading)
                } else {
                    Image(systemName: playback.isPlaying ? "pause.fill" : "play.fill")
                        .font(.system(size: 19))
                }
            }.frame(width: 44, height: 44).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(playback.isPlaying ? feedFlowStrings.audioPause : feedFlowStrings.audioPlay)
        .accessibilityValue(playback.isLoading ? feedFlowStrings.audioLoading : "")
        .accessibilityIdentifier(playback.isPlaying
            ? AudioPlayerAccessibilityIdentifiers.pause : AudioPlayerAccessibilityIdentifiers.play)
    }

    private var closeButton: some View {
        Button { playback.stop() } label: {
            Image(systemName: "xmark")
                .font(.system(size: 16))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(
            playback.isPreparingSpeech ? feedFlowStrings.cancelButton : feedFlowStrings.audioClosePlayer
        )
        .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.close)
    }

    private func expandedControls(episode: AudioEpisode) -> some View {
        VStack(spacing: 0) {
            seekBar(isReady: hasKnownDuration(episode))
            timeRow(isReady: hasKnownDuration(episode))
            HStack(spacing: 8) {
                AudioPlaybackSpeedMenu()
                if episode.kind != .speech {
                    Button {
                        playback.pause()
                        openExternal(episode.url)
                    } label: {
                        Label(feedFlowStrings.audioOpenExternal, systemImage: "arrow.up.forward.square")
                            .font(.caption)
                            .frame(maxWidth: .infinity, minHeight: 44)
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.external)
                }
            }
        }
    }

    /// The slider keeps its place while an article is prepared, so the player does not change size when it appears.
    private func seekBar(isReady: Bool) -> some View {
        Slider(
            value: Binding(
                get: {
                    // Without a duration the handle would wait at the end and slide back when it appears.
                    guard isReady else { return 0 }
                    return isScrubbing ? scrubPosition : min(playback.position, max(playback.duration, 1))
                },
                set: {
                    scrubPosition = $0
                    if !isScrubbing {
                        playback.seek(to: $0)
                    }
                }
            ),
            in: 0 ... max(playback.duration, 1),
            onEditingChanged: { editing in
                if editing {
                    scrubPosition = playback.position
                    isScrubbing = true
                } else {
                    playback.seek(to: scrubPosition)
                    isScrubbing = false
                }
            }
        )
        .disabled(!playback.canSeek)
        .opacity(isReady ? 1 : 0)
        .accessibilityHidden(!isReady)
        .accessibilityLabel(feedFlowStrings.audioSeek)
        .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.seek)
        .overlay {
            if !isReady {
                progressLine(fraction: playback.preparedFraction, color: .accentColor.opacity(0.35))
                    .frame(height: 6)
                    .animation(.smooth, value: playback.preparedFraction)
                    .accessibilityElement()
                    .accessibilityLabel(playback.isGeneratingSpeech ? feedFlowStrings.readerModeTtsPreparing : "")
                    .accessibilityValue(playback.preparedFraction.formatted(.percent.precision(.fractionLength(0))))
                    .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.prepared)
            }
        }
        .animation(.smooth, value: isReady)
        .padding(.top, 2)
        .onDisappear { isScrubbing = false }
    }

    private func timeRow(isReady: Bool) -> some View {
        HStack {
            Text(timeLabel(isScrubbing ? scrubPosition : playback.position))
                .opacity(playback.isPreparingSpeech ? 0 : 1)
                .accessibilityHidden(playback.isPreparingSpeech)
                .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.position)
            Spacer()
            if isReady {
                Text(timeLabel(playback.duration))
                    .accessibilityIdentifier(AudioPlayerAccessibilityIdentifiers.duration)
            } else if playback.isGeneratingSpeech, !playback.isPreparingSpeech {
                Text(feedFlowStrings.readerModeTtsPreparingRest).lineLimit(1)
            }
        }
        .font(.caption2.monospacedDigit())
        .foregroundStyle(.secondary)
        .padding(.bottom, 5)
    }

    /// The length of an article is unknown until all of its speech exists.
    private func hasKnownDuration(_ episode: AudioEpisode) -> Bool {
        episode.kind != .speech
            || (!playback.isPreparingSpeech && !playback.isGeneratingSpeech && playback.duration > 0)
    }

    private var progress: Double {
        playback.duration > 0 ? min(1, playback.position / playback.duration) : 0
    }

    private func timeLabel(_ seconds: Double) -> String {
        let value = Int(AudioPlaybackProgress.seconds(seconds))
        if value >= 3_600 {
            return String(format: "%d:%02d:%02d", value / 3_600, value / 60 % 60, value % 60)
        }
        return String(format: "%d:%02d", value / 60, value % 60)
    }
}
