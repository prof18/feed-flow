package com.prof18.feedflow.desktop.settings.search

import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.isBackupProvider
import com.prof18.feedflow.desktop.accounts.desktopTitle
import com.prof18.feedflow.desktop.settings.DesktopSettingsCategory
import com.prof18.feedflow.desktop.settings.DesktopSettingsSection
import com.prof18.feedflow.i18n.FeedFlowStrings
import java.text.Normalizer
import java.util.Locale

/**
 * Every searchable title in the desktop Settings window. Only the selected pane is composed, so rows cannot
 * register themselves: this list mirrors the panes and must change with them.
 */
@Suppress("LongMethod")
internal fun settingsSearchIndex(
    strings: FeedFlowStrings,
    supportedAccounts: List<SyncAccounts>,
    isCrashReportingAvailable: Boolean,
    isGridToggleVisible: Boolean,
    isSupportVisible: Boolean = false,
): List<SettingsSearchEntry> = buildList {
    fun page(category: DesktopSettingsCategory, pageTitle: String, title: String = pageTitle) =
        add(SettingsSearchEntry(category, title, pageTitle))

    fun rows(category: DesktopSettingsCategory, pageTitle: String, section: String?, vararg titles: String) =
        titles.forEach { add(SettingsSearchEntry(category, it, pageTitle, section, targetTitle = it)) }

    fun cardRows(category: DesktopSettingsCategory, pageTitle: String, section: String, vararg titles: String) =
        titles.forEach { add(SettingsSearchEntry(category, it, pageTitle, section, targetTitle = section)) }

    val general = strings.settingsAppTitle
    page(DesktopSettingsCategory.GENERAL, general)
    rows(
        DesktopSettingsCategory.GENERAL,
        general,
        strings.settingsAppearance,
        strings.settingsTheme,
        strings.settingsDesktopMultiPaneLayout,
        strings.settingsHideUnreadCount,
        strings.settingsReduceMotion,
        strings.settingsForceEnglish,
    )

    val accounts = strings.settingsSyncAndRefresh
    page(DesktopSettingsCategory.SYNC, accounts)
    add(
        SettingsSearchEntry(
            category = DesktopSettingsCategory.SYNC,
            title = strings.settingsAccounts,
            pageTitle = accounts,
            section = DesktopSettingsSection.ACCOUNTS,
        ),
    )
    supportedAccounts.filter { it != SyncAccounts.LOCAL }.distinct().forEach { account ->
        val section = if (account.isBackupProvider()) {
            strings.accountsBackupServicesTitle
        } else {
            strings.accountsReaderServicesTitle
        }
        add(
            SettingsSearchEntry(
                category = DesktopSettingsCategory.SYNC,
                title = account.desktopTitle(strings),
                pageTitle = strings.settingsAccounts,
                sectionTitle = section,
                section = DesktopSettingsSection.ACCOUNTS,
            ),
        )
    }

    val feedList = strings.settingsFeedListTitle
    page(DesktopSettingsCategory.FEED_LIST, feedList)
    val layout = strings.settingsFeedListSectionLayout
    rows(DesktopSettingsCategory.FEED_LIST, feedList, layout, strings.feedLayoutTitle)
    if (isGridToggleVisible) {
        rows(DesktopSettingsCategory.FEED_LIST, feedList, layout, strings.settingsFeedLayoutGridToggle)
    }
    cardRows(DesktopSettingsCategory.FEED_LIST, feedList, layout, strings.settingsFeedListScaleTitle)
    rows(
        DesktopSettingsCategory.FEED_LIST,
        feedList,
        strings.settingsFeedListSectionShowInList,
        strings.settingsShowDescription,
        strings.settingsDescriptionMaxLines,
        strings.settingsHideDuplicatedTitleFromDesc,
        strings.settingsShowImages,
        strings.settingsShowDate,
        strings.settingsShowUnreadDot,
        strings.settingsShowFeedSource,
    )
    rows(
        DesktopSettingsCategory.FEED_LIST,
        feedList,
        strings.settingsFeedListSectionDateTime,
        strings.dateFormatTitle,
        strings.timeFormatTitle,
    )
    rows(
        DesktopSettingsCategory.FEED_LIST,
        feedList,
        strings.settingsFeedListSectionOrder,
        strings.settingsFeedOrderTitle,
    )
    rows(
        DesktopSettingsCategory.FEED_LIST,
        feedList,
        strings.settingsFeedListSectionGestures,
        strings.settingsLeftSwipeAction,
        strings.settingsRightSwipeAction,
    )

    val reading = strings.settingsReadingTitle
    page(DesktopSettingsCategory.READING, reading)
    rows(
        DesktopSettingsCategory.READING,
        reading,
        null,
        strings.articleOpenMode,
        strings.settingsSaveReaderModeContent,
        strings.settingsPrefetchArticleContent,
        strings.toggleMarkReadWhenScrolling,
        strings.settingsReadArticlesTitle,
    )
    cardRows(
        DesktopSettingsCategory.READING,
        reading,
        strings.readerModeTextSettings,
        strings.readerModeFont,
        strings.readerModeFontSize,
        strings.readerModeTitleFontSize,
        strings.readerModeLineHeight,
    )

    val feeds = strings.feedsTitle
    page(DesktopSettingsCategory.FEEDS, feeds)
    add(
        SettingsSearchEntry(
            category = DesktopSettingsCategory.FEEDS,
            title = strings.importExportLabel,
            pageTitle = feeds,
            section = DesktopSettingsSection.IMPORT_EXPORT,
        ),
    )
    add(
        SettingsSearchEntry(
            category = DesktopSettingsCategory.FEEDS,
            title = strings.settingsBlockedWords,
            pageTitle = feeds,
            section = DesktopSettingsSection.BLOCKED_WORDS,
        ),
    )

    rows(
        DesktopSettingsCategory.SYNC,
        accounts,
        strings.settingsRefreshSectionTitle,
        strings.settingsRefreshFeedsOnLaunch,
        strings.settingsDesktopRefreshWhileOpen,
    )
    // The mobile apps call the same setting "Background refresh"; keep that wording searchable on desktop.
    add(
        SettingsSearchEntry(
            DesktopSettingsCategory.SYNC,
            strings.settingsSyncPeriod,
            accounts,
            sectionTitle = strings.settingsRefreshSectionTitle,
            targetTitle = strings.settingsDesktopRefreshWhileOpen,
        ),
    )

    val storage = strings.settingsStorage
    page(DesktopSettingsCategory.STORAGE, storage)
    rows(
        DesktopSettingsCategory.STORAGE,
        storage,
        null,
        strings.settingsAutoDelete,
    )
    rows(
        DesktopSettingsCategory.STORAGE,
        storage,
        strings.settingsClearDataTitle,
        strings.clearOldArticlesButton,
        strings.settingsClearDownloadedArticles,
        strings.settingsClearImageCache,
    )

    if (isSupportVisible) page(DesktopSettingsCategory.SUPPORT, strings.supportTheProject)

    val about = strings.settingsAboutAndHelp
    page(DesktopSettingsCategory.ABOUT, about)
    rows(DesktopSettingsCategory.ABOUT, about, strings.settingsHelpTitle, strings.reportIssueButton)
    rows(DesktopSettingsCategory.ABOUT, about, strings.settingsHelpTitle, strings.aboutMenuFaq)
    rows(
        DesktopSettingsCategory.ABOUT,
        about,
        strings.settingsHelpTitle,
        strings.openWebsiteButton,
        strings.aboutMenuContributeTranslations,
    )
    if (isCrashReportingAvailable) {
        rows(DesktopSettingsCategory.ABOUT, about, null, strings.settingsCrashReporting)
    }
    rows(DesktopSettingsCategory.ABOUT, about, null, "${strings.authorLabel} Marco Gomiero", strings.openSourceLicenses)
}

internal fun List<SettingsSearchEntry>.search(query: String): List<SettingsSearchEntry> {
    val needle = normalizeForSearch(query.trim())
    if (needle.isEmpty()) return emptyList()
    val byTitle = filter { normalizeForSearch(it.title).contains(needle) }
    val bySectionOrPage = filter { entry ->
        entry !in byTitle &&
            listOfNotNull(entry.sectionTitle, entry.pageTitle).any { normalizeForSearch(it).contains(needle) }
    }
    return byTitle + bySectionOrPage
}

internal fun normalizeForSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)

private val COMBINING_MARKS = Regex("\\p{M}+")

internal data class SettingsSearchEntry(
    val category: DesktopSettingsCategory,
    val title: String,
    val pageTitle: String,
    val sectionTitle: String? = null,
    // Title of the row or SettingsSection to highlight; null only opens the page.
    val targetTitle: String? = null,
    // Subpage of the category the entry lives in; null for the category's root page.
    val section: DesktopSettingsSection? = null,
)
