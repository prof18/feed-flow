# Google Reader sync

FreshRSS, Miniflux and BazQux share one sync, `GReaderRepository.sync()`. It compares the server's full lists of unread and bookmarked articles with the local database, then downloads by ID what is missing.

## Request order

1. `subscription/list`: feeds and categories.
2. `stream/items/ids`, twice in parallel: the unread and the bookmarked IDs, following the continuation up to `ID_LIST_LIMIT` (10,000) each.
3. The states from both lists are applied to the stored articles. When a list is cut at the limit, an article missing from it keeps its state.
4. `stream/items/contents`: the listed articles that are not stored, newest first, up to `MAX_DOWNLOADS_PER_LIST` (1,000) per list and 100 per request. Each answer is saved at once with its own read and bookmark state.
5. The start time of the sync becomes the last sync date. This happens only when everything above succeeded.

A sync without changes needs only the first three requests. A larger backlog fills in over the next syncs. Syncs never overlap: sign-in, adding a feed and the iOS refresh wait for a running one.

## Rules

- **No `ot` filter.** The servers compare it with different dates (FreshRSS the arrival, Miniflux the publish date), so articles that arrive late or were hidden would never be downloaded.
- **Local changes win.** Read states wait in `read_status_pending_action` until the server accepts them. Articles changed around a running sync are left alone by its older lists.
- **Read articles are not downloaded**, unless they are bookmarked. An article deleted on the device comes back only when it is bookmarked.
- **Notifications.** An article is announced only when the server fetched it after the last sync, with a margin of 10 minutes, and its feed was synced before.
- **Skipped articles.** Listed articles without a link or text, or left out of an answer, are not requested again until the app restarts. Those of an unknown feed are requested again when the feed appears.
- **Mark all as read** on the timeline also covers the unread IDs of the last sync that are not stored. When a feed is hidden from the timeline it covers only stored articles, because the feed of the others is unknown.
- **iOS quick refresh.** When its time budget is used up, the sync stops downloading and keeps the last sync date, so the remaining articles are still announced later.
- **BazQux** needs the long form of the IDs (`tag:google.com,2005:reader/item/…`), because it reads a bare ID as decimal.

## Known limits

- More than 10,000 unread or bookmarked articles: the oldest ones are neither downloaded nor updated.
- FreshRSS leaves feeds whose visibility is "show in its feed" only out of the unread list, so their articles don't arrive.
- Text changed on the server after the download is not updated.
- After an app restart and until the next sync, mark all as read covers only stored articles.

## Tests

`FakeGReaderServer` in `feedSync/test-utils` keeps articles in memory and answers like the chosen service: paging, stream filters and tag edits. Use it for sync behaviour, as `FeedFetcherRepositoryGReaderSyncTest` does. The fixed mocks (`FreshRssMocks.kt` and the others) are enough for a single request. The fixtures are trimmed by hand: a field missing there can still be sent by the server.
