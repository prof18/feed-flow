import MediaPlayer
import XCTest

@MainActor
final class AudioPlaybackArtworkTests: XCTestCase {
    /// MediaPlayer asks for the now-playing image on a background queue.
    func testNowPlayingArtworkIsReadableFromABackgroundThread() async throws {
        let size = CGSize(width: 8, height: 8)
        AudioArtworkURLProtocol.bytes = UIGraphicsImageRenderer(size: size).pngData { $0.fill(CGRect(origin: .zero, size: size)) }
        URLProtocol.registerClass(AudioArtworkURLProtocol.self)
        defer { URLProtocol.unregisterClass(AudioArtworkURLProtocol.self) }
        let controller = AudioPlaybackController(positionStore: TestAudioPlaybackPositionStore())
        defer { controller.stop() }
        let episode = AudioEpisode(
            itemId: "episode",
            url: URL(fileURLWithPath: "/episode.mp3"),
            title: "Episode",
            subtitle: nil,
            artworkURL: URL(string: "https://\(AudioArtworkURLProtocol.host)/cover.png")
        )

        controller.start(episode, autoplay: false)
        let deadline = ContinuousClock.now + .seconds(20)
        while controller.artwork == nil, ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }
        // Safe: only the detached task below uses it.
        nonisolated(unsafe) let artwork = try XCTUnwrap(controller.artwork)
        let hasImage = await Task.detached { artwork.image(at: CGSize(width: 8, height: 8)) != nil }.value

        XCTAssertTrue(hasImage)
    }
}
