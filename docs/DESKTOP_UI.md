# Desktop UI contract

FeedFlow desktop is a calm reading workspace: a complete subscription tree, clear article hierarchy, and a comfortable reader. Jewel supplies controls, keyboard focus, semantic colors and platform conventions. Android keeps its existing presentation and AndroidX Compose dependencies. Desktop has its own presentation; shared business logic remains independent of either toolkit.

## Type and density

`DesktopDesignTokens` is the source of chrome typography and spacing. IBM Plex Sans is bundled for offline chrome rendering: 14sp/20sp body, 12sp/18sp metadata and 18sp semibold section headings. Reader font size and line height remain user controlled; article titles retain their existing user scale, and reader title remains body plus 16sp. Resource fonts use explicit variable-weight settings. Missing glyphs use the Compose/Skia/JBR fallback path; Arabic and other uncovered scripts require native verification rather than assuming the Latin font covers them.

Spacing uses 4/8/12/16/24/32dp. Navigation rows have a 32dp minimum, settings rows 36dp, icon actions 32–36dp and the main toolbar 56dp. Treat these as minimums, not fixed heights: text scaling and long translations must be allowed to expand content. Forms use a single primary action, clear secondary/cancel actions and contextual status/error feedback.

## Color and interaction

Preserve accepted white/light, charcoal/dark and black/OLED surfaces. Jewel foreground, border, focus, disabled and selection colors are semantic; blue is the action accent. OLED always uses dark control styling even if its preference is supplied independently of the dark flag. Chrome and component styles update in the mounted composition when the theme changes; cached styles must include the concrete theme values they depend on.

Normal text targets contrast 4.5:1; large text and control/focus boundaries target 3:1 against their actual adjacent surface. Do not reduce readable text opacity to communicate selection. Active selection is distinct from inactive selection, and keyboard focus stays visible when selection changes. Native captures remain the acceptance evidence for rendered contrast and clipping.

Icon actions have accessible names and tooltips containing the action and shortcut. Pointer and keyboard expose the same actions. Escape cancels transient work without mutation and returns focus to the initiator. Use concise, localized labels and inline validation; never show implementation or migration details in the product UI. Motion is limited to useful pane transitions and respects reduced motion. No decorative gradients or cards.

Buttons use an 8dp corner radius, including icon hover/selection backgrounds and
primary/outlined actions. The desktop theme applies the shape while preserving
Jewel's semantic colors, focus outlines, padding and hit targets.

Selection highlights share a softer 12dp corner radius across feed navigation,
settings categories, account and license lists, article rows, popup menus and
settings choices. Focus outlines follow the same shape as their selection surface.

Choice preferences share a settings row with the title on the left and a stable,
rounded value dropdown on the right. The popup marks the current value with a
trailing checkmark and retains Jewel's pointer and keyboard selection behavior.
Keyboard navigation highlights options; Enter saves the highlighted choice, and
Escape or clicking outside dismisses the menu without changing the preference.
Narrow content and enlarged text stack the control below the label; menu options
wrap within the available settings width. Disabled controls expose their state
and cannot change preferences. Optional supporting text uses the secondary color.

Settings pages use `SettingsPage` (22sp title, content capped at 680dp) holding
`SettingsSection` cards: rounded 10dp grouped surfaces with hairline separators
between rows. Rows keep the label on the leading side and the control on the
trailing side. Boolean preferences use `SettingsSwitch` (the whole row toggles,
exposed as a switch). Navigation rows (`SettingsActionRow`) show a chevron or an
external-link icon; destructive actions use `ConfirmationSetting`, a red action row
that confirms before running.

## Workspace and windows

Sidebar preferred width is 248dp, clamped to 200–360dp; article list preferred width is 380dp with 300dp minimum; reader minimum is 360dp. Pane eligibility depends on actual available width and requested visibility. Persist requested widths and clamp effective widths without discarding reading context. Reader text is at most 720dp wide with 32dp horizontal margins where space permits.

Settings and Feed suggestions are modeless windows: the main window stays usable while they are open, and choosing them again raises the open window. Add feed, Edit feed and alerts stay document-modal, because they act on one item and have a save or confirm step.

Settings starts at 960×720dp and remains resizable down to 680×520dp; its navigation is 216dp at wide size and 184dp at minimum, with a monochrome icon per category, and detail content scrolls vertically. A search field above the categories (Cmd+F on macOS, Ctrl+F elsewhere) filters a static index of row, section and page titles in the current language; while it has text the category list becomes a result list, and opening a result selects its page, scrolls the row (or its section card, for sliders and reader text controls) into view and briefly tints it. Account services, Import and export and Blocked words are found by name and open their subpage. A search jump returns About & help and the accounts overview to their root page (`OnSettingsSearchJump`); Escape in Settings never throws typed work away: it clears a non-empty query, otherwise goes back one level, otherwise does nothing on macOS; on Windows and Linux it then closes Settings unless an account or blocked-word draft holds text (`settingsEscapeAction` in `settings/SettingsEscape.kt`). When a pane gains, renames or removes a row, update `settingsSearchIndex` in `settings/search/SettingsSearchIndex.kt`. Its pages are General, Feeds, Sync & refresh, Storage, Feed list, Reading, and About & help; Mac App Store builds that can sell tips also show Support the project before About & help. Settings entry points raise the same window and select the relevant page. On macOS, Settings (⌘,) and About live in the native application menu and open Settings (About opens About & help); on Windows and Linux, Settings stays under File (Ctrl+,). On Windows and Linux, Help ends with About FeedFlow, which opens Settings at About & help. File keeps Import and export (opens the Feeds → Import and export subpage), the conventional home for OPML import/export in Mac RSS readers; Accounts is reached only through Settings. Linux says Quit (Ctrl+Q) and Windows says Exit. Blocked words live only in Settings > Feeds > Blocked words. The Feed menu has Add feed, Feed suggestions and Mark all as read; the sidebar's Feed Sources "+" opens the same add options as mobile (Add feed…, Feed suggestions…, Import feed from OPML…), and its tooltip reads Add feeds. Import feed from OPML… opens Settings at Feeds › Import and export and starts the file picker; progress and results show on that page. The sidebar has no footer actions. Ordinary Settings opening remembers the last page. Native title bars, owner relationships and focus return must be checked on each target OS.

Accounts and blocked words live inside Settings. A category page lists its subpages as chevron rows, and each subpage opens in place with a back link to its category at the top: Feeds has Import and export and Blocked words; Sync & refresh has an Accounts row (showing the current account) above its Refresh section (Refresh feeds on app start, Refresh while open). The Accounts subpage is a single column: a card for the current account (with Manage when connected), then Reader services and Backup services cards; services that cannot be used while another account is connected are dimmed and explain why. Opening a service shows a subpage with a Back to services link, a header (icon, name, description), and the provider's connect form or connected-state card. Account credentials and blocked-word drafts stay in memory for the Settings session; changing pages preserves drafts and pending operations. Import/export is a Feeds subpage, with progress owned by the Settings window and native file pickers owned by that window. Licenses and library details are inline About & help subpages. Every subpage, the account page and both Licenses pages included, goes back through one `SettingsBackLink` and has no Done button; each link registers with the window's `SettingsBackDispatcher`, which Escape uses to go back from the deepest page. Add/edit feed and feed suggestions remain separate task windows.

General owns theme selection. Feed list groups its rows as Layout, Show in list, Date and time, Order and Gestures. Reading owns "Mark as read when scrolling" and the "Read articles" picker (Keep in list, Hide on next refresh, Hide right away), and View keeps a show-read quick toggle and sorting for quick adjustments. Reading also owns reader font size and line height; the reader toolbar exposes the same live controls in an anchored popover. Changing either control updates an already-open reader. Storage groups auto-delete and the confirmed cleanup actions, and Feeds links to the Import and export and Blocked words subpages. Refresh, add/edit feed, mark all read and sync remain quick actions.

The sidebar is the single home for feed navigation and management. There is no
separate Feed Sources window or footer launcher. Source/category context menus,
multi-selection, batch move/delete and drag-and-drop operate in the sidebar.
Selection controls appear only while feeds are selected; the source heading's
options menu keeps expand/collapse-all actions available.

Sidebar rows start at 32dp and grow for enlarged text. Feed icons are 16dp;
source and category names use a single ellipsized line with full-name tooltips.
Feed-source unread counts sit 8dp from the trailing row edge, leaving the remaining
width for source titles. Category totals sit before their disclosure controls;
both remain centered on the same row. Section dividers use 8dp vertical spacing.

Every category, including the last, expands and collapses through vertical size
movement using the existing sidebar spring. Feed rows remain lazy and are retained
until their collapse finishes. Reordering uses placement animation without fades;
placement animation pauses during category expansion so it does not compete with
the changing row heights. Keyboard navigation skips closing rows while accounting
for their temporary list slots. Reduced motion applies the final state immediately.

Decorated Linux windows preserve their requested initial outer size when X11
replaces estimated title-bar insets after mapping. The correction can arrive
after the native window-open event for frames. A desktop-only observer restores
size once at opening or on a resize that exactly matches the inset change; it
detaches after correction, the first unrelated resize after opening, or window close. Later
user resizing remains unrestricted. Dialog windows attach it through the pinned
Compose `SwingDialog` initialization hook so the observer exists before the first
native open. The startup splash is undecorated and needs no inset correction.

## Main window geometry

The main window reopens with its last size, position and placement (floating,
maximized or fullscreen) through [WinKeep](https://github.com/prof18/winkeep)
(`com.prof18:winkeep` from Maven Central). `Main.kt` creates the state with
`rememberWinKeepState`, composes the `SwingWindow` only once it is ready, and
attaches `WinKeepEffect` inside it. WinKeep fits the window fully on one monitor,
raises it to `MAIN_WINDOW_MINIMUM_SIZE` (360 × 294), and runs its own one-time
Linux inset correction, so the main window does not use the observer above.

`FeedFlowWindowStateStore` keeps the geometry in the `DESKTOP_WINDOW_*` keys of the
`feedflow` (release) or `feedflow-dev` (debug) Preferences node. Those keys predate
WinKeep, so existing users keep their window and an older build still reads what
this one writes. The keys hold no monitor, so WinKeep restores on the
monitor that overlaps the saved bounds most. `DesktopWindowSettingsRepository`
flushes the same Preferences node that backs `Settings`.

On Windows and Linux, closing the window quits; on macOS it only hides the window
(`MainWindowVisibility`, after saving its geometry) and FeedFlow stays in the Dock,
where pending changes still upload when the window loses focus. A Dock click, a
second launch, a `feed://` or `feedflow://` link and Settings or About in the app
menu bring it back through `requestMainWindowActivation()`. Secondary windows
(Add feed, Feed suggestions, Edit feed, Settings) are owned by the main window, so
they show only while it is on screen; one opened while it is hidden appears with it.

Quitting runs `MainWindowCloseSequence` in four steps: `saveOnClose()`
while the window still shows; show the sync progress screen; stop scheduled
refreshes and run the backup, on their own IO scope; the database close;
then exit. After 5 seconds the progress screen shows Quit now: it stops waiting
for the backup, skips the database close and exits. Pending changes stay stored
and upload at the next backup, and the next upload deletes any `cloud-upload-*.db`
snapshot the quit left behind. On Windows and
Linux the File menu's Exit item sends the same close request. On macOS, ⌘Q, Dock
Quit and logout reach the app's quit handler (`installMacOsQuitHandler`), which
runs the sequence without answering the quit request, so logout is never reported
as cancelled; a close request while it runs keeps the sync screen visible. While the window is
open, WinKeep saves changes 250 ms after they settle without flushing them, so a
force-quit can lose the geometry changed since the last flush.

## Menus, shortcuts and secondary windows

In the multi-pane layout the reader toolbar starts with one button, Expand reader, which becomes Restore article list while the reader is expanded. There is no Close: another article replaces the open one, and restoring keeps it open. The single-pane reader has Back in the same place.

Menu commands come from `DesktopMenuCommands`: screens register what they can do while visible and clear it on dispose, so items are disabled when meaningless. Menu items show the localized strings as they are, with no per-OS casing. The Article menu acts on the article open in the reader: Previous/Next article (⌘[ / ⌘]), bookmark (⌘D), Mark as unread or read (⇧⌘U), Open in browser (⇧⌘O), Copy link (⇧⌘C), Expand reader (⇧⌘↩), which becomes Restore article list while the reader is expanded; Windows and Linux use Ctrl. View has Search (⌘F) and Show or Hide sidebar (⌃⌘S, Ctrl+B elsewhere), which follows the sidebar's state. File always shows Back up now, enabled only while changes wait to upload. Neither it nor Import and export has a shortcut. macOS also gets a Window menu with Minimize (⌘M), Zoom and Bring all to front. Every secondary window and alert closes with ⌘W on macOS and Ctrl+W on Windows and Linux, the same request as its close button; the shortcut is handled inside the window (`DesktopDialogWindow`), so a focused text field cannot swallow it. On macOS ⌘W in the main window sends it the same close request, and File › Close closes the active window; that menu item carries no accelerator, so one key press reaches only the window's own handler. Reader toolbar tooltips show the matching shortcut. There is no custom Edit menu: Compose text fields already handle the standard editing shortcuts, and menu accelerators would intercept them. Help starts with Keyboard shortcuts, a modeless window that lists the shortcuts of the running OS. Menu accelerators, toolbar tooltips and that window all read `DesktopMenuShortcut`; keys handled inside panes are listed from `keyboardShortcutSections`, which must change together with the key handler it describes.

Article list rows put the time at the trailing end of the source line, so rows never reserve a separate footer line; card and hero layouts show it in their footer. Rows have no inline action buttons: hover only tints the row, and nothing appears or shifts. Bookmark and read/unread are in the right-click (or Shift+F10 / Menu key) context menu, the configurable trackpad swipe actions and, for the open article, the Article menu and the reader toolbar, where read/unread is under More options.

Keyboard reading: in the reader, Space and Shift+Space, Page Up/Down, Home/End, Up/Down and ⌘↑/⌘↓ scroll the article (instantly when reduce motion is on), and clicking the article focuses the reader so these keys work. In the article list, Up/Down, Page Up/Down and Home/End move the focused row; the list slides to keep that row in the middle (no slide with reduce motion on, or for Home/End), except near its start and end. A mouse click leaves the list in place unless the row is cut off. These keys work without a click first: when focus rests on the window itself, after launch or when no row can take it back from the reader, the first one selects the row the list last had, or the top visible one. In the two-pane layout, releasing one of these keys opens the focused article in the reader and marks it read, while focus stays in the list; articles that would open in a browser do not open, and Enter still opens one and moves focus to the reader. The reader's previous and next buttons centre the open article in the list the same way. Escape in the reader returns focus to the open article's row: in two panes it also leaves reader fullscreen, and when the reader is its own screen it goes back to the list first.

Klead writes an HTML `<details>` block into the Markdown as `<details>` and `<summary>` tags, each on a line of its own. `DetailsProcessorExtension` parses exactly that shape, before Jewel reads the tags as loose HTML, and `DetailsRendererExtension` shows a summary row that expands and collapses the body by click, Enter or Space. A block starts collapsed unless it has the `open` attribute.

In the multi-pane layout, search opens inline in the article-list pane: the sidebar and reader stay visible, results open in the reader pane, and Back or Escape returns to the list. The single-pane layout keeps search as its own screen.

Add and Edit feed pick the category with an inline dropdown that ends with "New category…"; renaming and deleting categories happens from the sidebar. Both forms have Cancel next to the primary action, and Edit feed keeps Delete feed on the leading side. Changing a single feed's category uses the same move dialog as moving a selection. Feed suggestions use a category list on the left and feeds on the right; below 560dp the categories collapse into a dropdown. Dialog footers come from `DialogActionButtons`: Cancel comes before the primary action on macOS and Linux and after it on Windows.

## Migration and verification

Confirmation dialogs label their action with a verb (Delete, Mark as read, Move) and name what a delete acts on. The filled button is the one with initial focus: destructive dialogs fill and focus Cancel and outline the action in the error colour; other dialogs fill and focus the action. Tab and Shift+Tab move between the two; Enter activates the focused button, and Escape cancels the current dialog. The move dialog opens on the category the whole selection already sits in; feeds in different categories open with nothing picked, so Move stays disabled until a destination is chosen. The message scrolls above a pinned, wrapping footer whose controls grow with text size. The reusable dialog wrapper saves the focused control and restores it when its native window becomes active again. Native focus and Compose control focus are separate asynchronous states; tests wait for both rather than assuming window activation alone restores a launcher.

The desktop theme is Jewel styling, with no Material controls/theme wrappers or shared UI imports. Retained Material icon vectors are rendered by Jewel Icon. Reader eligibility, browser fallback, pagination and sync contracts remain binding. Native window backgrounds use the same panel color as Compose content and react to theme changes. The splash window is created after the saved preference is available, so its initial palette is selected rather than guessed from the system appearance. Settings initialization remains asynchronous; this adds no independent preference reader or storage contract.

Theme behavior tests mount once, change light/dark/OLED state, verify cached selection/text/icon/focus values and retain composition identity and keyboard focus. Resource tests verify the offline font and license. Numeric-token assertions do not certify appearance.

Capture main, preferences and a form in every theme at 100%, 150% and 200% OS scale, including the largest in-app text, long English labels and Arabic RTL. Check widths 500, 741, 1024 and 1463dp, a constrained 600dp height and maximized windows.

## Bundled font provenance

Source: [Google Fonts IBM Plex Sans](https://github.com/google/fonts/tree/0b58fb370093f9a9f4ff785d94405710b79de67c/ofl/ibmplexsans), commit `0b58fb370093f9a9f4ff785d94405710b79de67c`.

- `IBMPlexSans[wdth,wght].ttf`, stored unchanged as `fonts/IBMPlexSans.ttf`: 537,244 bytes, SHA256 `3b031aa4216174205bd8471f88a49b91f093169e9e87bd5262242bc5967fe2e3`.
- `OFL.txt`: 4,456 bytes, SHA256 `7e6b2818edbd8f6a01ae80641cc8f16a51080d08fb4e532be3a0b6f74adb07da`.

The SIL Open Font License accompanies the unmodified font. Retain both when packaging. The original reserved font name is preserved.

## Presentation ownership

Desktop support lives under desktopApp's ui and testing packages. Use its strings,
reduced-motion helpers, image loader and action bundles; consume display states
and sync-error mapping from shared presentation. AppContent calls the desktop-owned
DesktopUiEnvironment facade. Jewel controls, Markdown rendering and theme adapters
live exclusively in desktopApp. Desktop owns feed-logo rendering, reader fades, menu entries
and spacing.
App-owned component and test names describe their purpose without a Jewel prefix
or suffix. Reusable controls live in `desktop.ui.components`; feature-specific
content remains in its feature package. Keep upstream Jewel API names intact.
Android owns its presentation and
uses AndroidX Compose dependencies with the Compose BOM independently.

## Build and validation

Plain `:desktopApp:jvmTest` runs the desktop suite. Desktop compilation, tests and packaging use JBR25; the Gradle host and shared/mobile toolchains remain Java21.

Compose's default desktop bundle includes the obsolete Material runtime. Desktop excludes that dependency in both main and test configurations; Jewel supplies the controls and retained icon vectors remain available. Do not use the deprecated `androidx.compose.desktop.DesktopTheme` or `DesktopMaterialTheme` helpers: they depend on that retired runtime.

For UI checks, run the app with `./gradlew :desktopApp:hotRunJvm` (or `desktopApp:run`) and drive it with `.scripts/desktop-ax.sh` and sigillum, as `AGENTS.md` → Running & validating the Desktop app describes. Desktop ProGuard is disabled; Android R8 remains enabled.
