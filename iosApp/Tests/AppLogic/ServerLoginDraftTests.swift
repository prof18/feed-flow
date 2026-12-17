import Testing

struct ServerLoginDraftTests {
    @Test func emptyDraftAsksForTheServerFirst() {
        #expect(ServerLoginDraft(hasServerUrl: true).firstMissingField == .serverUrl)
    }

    @Test func serviceWithoutServerUrlAsksForTheUsernameFirst() {
        #expect(ServerLoginDraft(hasServerUrl: false).firstMissingField == .username)
    }

    @Test func blankUsernameIsMissing() {
        let draft = ServerLoginDraft(
            hasServerUrl: true,
            serverUrl: "https://rss.example",
            username: "  ",
            password: "secret"
        )

        #expect(draft.firstMissingField == .username)
    }

    @Test func completeDraftMissesNothing() {
        let draft = ServerLoginDraft(
            hasServerUrl: true,
            serverUrl: "https://rss.example",
            username: "reader",
            password: "secret"
        )

        #expect(draft.firstMissingField == nil)
    }
}
