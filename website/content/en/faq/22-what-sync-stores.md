---
title: "What does sync save? Are my settings synced?"
weight: 220
---

With iCloud, Dropbox or Google Drive, FeedFlow saves a file in an app-specific folder of your storage (it can't see your other files) containing your feeds, categories, and read and bookmarked articles. Article content isn't included.

Settings, blocked words and widget configuration stay on each device and aren't synced. The sync file isn't encrypted by FeedFlow, so it's protected by your storage account.

With a reader service (FreshRSS, Miniflux, BazQux, Feedbin), what's synced is decided by the service.

With FreshRSS, Miniflux and BazQux, FeedFlow downloads your unread and bookmarked articles, up to 10,000 of each. Each refresh downloads up to 1,000 of each, newest first, so a large backlog fills in over the next refreshes. Articles you already read somewhere else aren't downloaded.
