# Reader speech playback

Reader speech turns the displayed article title and body into temporary audio on Android and iOS. When present, the article title is spoken first, followed by the article body. The player's fallback label for an absent or blank title is not spoken. Missing and blank titles retain the renderer's distinct duplicate-heading rules and have distinct speech identities. Feed-content and URL-less reader items use the same flow. Desktop has no speech control, and there is no voice picker.

Klead reads language metadata from the original page before extraction removes its surrounding markup. An unambiguous article or main declaration takes priority, followed by the HTML/body declaration, a single content wrapper, Content-Language metadata, and Open Graph locale. FeedFlow preserves Klead's language in its cached reader wrapper and reads that stored value without reparsing the article HTML or duplicating Klead's detection rules. Feed-provided HTML also uses Klead's language metadata while retaining its original markup. Cached content without stored language metadata uses native language detection. Invalid or conflicting declarations do not select an arbitrary voice.

When metadata is absent, both platforms attempt to identify the language from a bounded sample of the narration and require at least 80% confidence. Android uses the system text classifier on Android 10 and newer; iOS uses NaturalLanguage. Older Android versions, unavailable classifiers, or inconclusive detection use the system default voice. A known language without an available matching voice produces a retryable generation error instead of reading it in a different language. One voice is used for the entire article, so individual foreign-language quotations do not switch voices.

Speech is synthesized silently and plays through the existing podcast player. Playback starts as soon as the first text segment has audio, and the remaining segments join while the article plays. This supports seek, pause/resume, playback speed, background playback, and the platform's system media controls. Only one audio source is active at a time. Starting a podcast or another speech item replaces the current source. Speech progress is keyed by article identity and a versioned hash of its title, content, and declared language. Changing the language regenerates narration; audio and saved positions from the previous default-voice implementation are not reused. The generated audio lives in one temporary directory; closing playback or replacing the cached narration removes it. The first preparation in a new app process also removes orphaned speech directories left by a forced termination.

Generation uses the captured title and displayed body text, not a fresh page fetch. Shared extraction decodes body entities once, preserves inline text and narrative content inside figures, and skips metadata, comments, captions, hidden content, scripts, styles, and media or embedded-object subtrees. The title is treated as plain text. Matching duplicate `h1` and `h2` subtrees are suppressed using the reader renderer's rule; repeated paragraphs are preserved and cached content is unchanged. Text is split at no more than 500 UTF-16 code units per native request, preferring sentence and whitespace boundaries and backing off when a boundary would split a surrogate pair. This preserves code points, not full grapheme clusters.

Static inline `display:none` hides the whole subtree. Inline `visibility:hidden` and `visibility:collapse` hide inherited text while allowing explicitly visible descendants. Declaration order and `!important` precedence are respected for recognized literal values. Extraction does not resolve stylesheets, CSS variables, or dynamic styles.

Android uses `TextToSpeech.synthesizeToFile` and iOS uses the native synthesizer to write one audio file per text segment. Both enforce a 256 MiB output limit for one article and a 60-second timeout for each segment. Android also applies a 15-second native initialization timeout. Generation errors leave a retryable failure state. Cancellation, replacement, and close clean up incomplete or owned temporary output. Once it has started, playback follows the podcast player's normal lifecycle, including its background and system-control behavior.

Android uses the installed system TTS engine to generate each bounded text segment, one PCM WAV file per segment. `AndroidAudioPlayer` plays those files as one Media3 playlist and adds each new segment to it. A text that produces no audio is skipped. Direct [`TextToSpeech.speak()`](https://developer.android.com/reference/android/speech/tts/TextToSpeech) uses the system speech queue, which exposes no seek or pause/resume API. Generated files let the shared player provide measured duration, seeking, saved progress and the same media controls as podcasts.

iOS writes one CAF file per segment. `AudioPlaybackController` plays the files through an `AVQueuePlayer` that holds up to three segments at a time. Seeking rebuilds that queue at the target segment. `NativeSpeechSynthesizer` treats only the `didFinish` delegate call as the end of a segment: iOS 27.2 also sends empty buffers in the middle of a longer text, and iOS 27.3 sends none.

`SpeechTrack` maps the segments to article positions: the UI, saved progress and seeking all use the position in the whole article. On Android, `SpeechSessionPlayer` wraps ExoPlayer for the media session only, so the notification shows one article without next or previous buttons.

On both platforms, the player has these states while an article is generated:

- **Preparing**: nothing is playable yet. The player shows a spinner and Cancel, no times, and the reader action is Stop listening. Both close the player. An article with a saved position keeps preparing until its audio reaches that position, and starts at the beginning when the finished audio turns out to be shorter.
- **Playing while generating**: the elapsed time, pause and speed work. "Preparing…" stands in for the total time because the length is not known yet, and neither the player nor the system controls offer seeking.
- **Waiting**: playback caught up with generation. The player shows loading, keeps the play or pause choice and continues with the next segment. The system controls stop their clock. On Android, the session reports buffering, which keeps the service in the foreground; Android can slow synthesis down on a locked device, so a pause there can be longer.
- **Complete**: the seek bar and the total time take their places. The track stays cached until the player closes or another article replaces it.

Until the article is complete, a bar without a handle holds the place of the seek bar. It fills up with the share of the article text that has audio (`SpeechTrack.preparedFraction`), like buffering. The player therefore keeps its size, and its buttons do not move when the seek bar appears.

If synthesis fails after playback started, the available audio plays to its end before the error and Retry appear. Retry synthesizes only the missing segments and continues from there. If the missing text turns out to have no audio, the article counts as finished. A failure before playback shows at once, and Retry keeps the finished segments. Starting a podcast removes an unfinished track and keeps a complete one.

On Android, audio-service teardown cancels pending speech preparation and releases its cached audio after saving progress. A late synthesis result cannot reopen playback after the service has stopped. Deterministic player tests cover this teardown race; native synthesis timing does not provide a reliable preparation window for a Maestro task-dismissal test.

If the system removes a speech cache file, Retry regenerates the captured narration and restores its saved speech position. A playback failure with all files present reloads them at the same position. Cache eviction is covered by deterministic player tests.

## Validation

Focused deterministic tests cover text extraction, native generation, and shared player behavior:

Extractor tests cover missing/blank title semantics and static inline visibility. Language tests cover metadata preservation, feed fragments, voice selection, detection fallback, missing voices, and cache replacement when the language changes. Android and iOS player tests verify that display fallbacks never enter narration and that language-aware identities remain stable.

```sh
./gradlew --quiet --console=plain :shared:jvmTest --tests "com.prof18.feedflow.shared.domain.tts.ReaderSpeechTextTest"
./gradlew --quiet --console=plain :shared:jvmTest --tests "com.prof18.feedflow.shared.domain.tts.TtsTextExtractorTest"
./gradlew --quiet --console=plain :androidApp:testGooglePlayDebugUnitTest --tests "com.prof18.feedflow.android.audio.AndroidSpeechAudioGeneratorTest"
./gradlew --quiet --console=plain :androidApp:testGooglePlayDebugUnitTest --tests "com.prof18.feedflow.android.audio.AndroidAudioPlayerTest"
./gradlew --quiet --console=plain :androidApp:testGooglePlayDebugUnitTest --tests "com.prof18.feedflow.android.audio.SpeechSessionPlayerTest"
./gradlew --quiet --console=plain :androidApp:testGooglePlayDebugUnitTest --tests "com.prof18.feedflow.android.audio.AudioPlayerDockTest"
xcodebuild -project iosApp/FeedFlow.xcodeproj -scheme AudioPlaybackTests -destination 'platform=iOS Simulator,name=iPhone 18 Pro' test -quiet
```

The Android generator tests use an injected fake synthesis engine; they do not produce audible speech. Audio-player and iOS audio-playback tests cover duration, seeking, pause/resume, speed, identity, and lifecycle behavior. These tests do not prove that a device emitted sound. Validate audible title/body order, background playback and system controls on a physical Android and iOS device. Also check preparation latency with representative long articles; it depends on the installed system voice and device. Maestro can verify visible controls and player state, but cannot confirm audible output.
