package com.prof18.feedflow.desktop.shortcuts

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.input.key.nativeKeyCode
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.isMacOs
import java.awt.event.KeyEvent

/**
 * Every menu accelerator of the desktop app. The menus, the toolbar tooltips and the
 * Keyboard shortcuts window all read this table, so they cannot drift apart.
 */
internal enum class DesktopMenuShortcut(
    // The ⌘ (Ctrl off macOS) shortcut; null for the entries that differ by OS.
    private val commandKey: Key? = null,
    private val shift: Boolean = false,
) {
    AddFeed(Key.N),
    Refresh,
    MarkAllRead(Key.A, shift = true),
    FeedSettings(Key.E),
    Search(Key.F),
    ToggleSidebar,
    PreviousArticle(Key.LeftBracket),
    NextArticle(Key.RightBracket),
    ToggleBookmark(Key.D),
    ToggleRead(Key.U, shift = true),
    OpenInBrowser(Key.O, shift = true),
    CopyLink(Key.C, shift = true),
    ExpandReader(Key.Enter, shift = true),
    Settings(Key.Comma),
    Quit,
    Minimize,
    ;

    fun keyShortcut(os: DesktopOS): KeyShortcut? = keys(os)?.toKeyShortcut()

    fun label(os: DesktopOS): String? = keys(os)?.label(os)

    private fun keys(os: DesktopOS): ShortcutKeys? = when (this) {
        Refresh -> if (os.isMacOs()) ShortcutKeys(Key.R, meta = true) else ShortcutKeys(Key.F5)
        ToggleSidebar -> if (os.isMacOs()) {
            ShortcutKeys(Key.S, meta = true, ctrl = true)
        } else {
            ShortcutKeys(Key.B, ctrl = true)
        }
        // Windows closes with Alt+F4, which belongs to the OS; Ctrl+Q is the Linux convention.
        Quit -> when (os) {
            DesktopOS.MAC -> ShortcutKeys(Key.Q, meta = true)
            DesktopOS.LINUX -> ShortcutKeys(Key.Q, ctrl = true)
            DesktopOS.WINDOWS -> null
        }
        Minimize -> if (os.isMacOs()) ShortcutKeys(Key.M, meta = true) else null
        else -> command(os, checkNotNull(commandKey) { "$this has no shortcut" }, shift)
    }
}

/** ⌘ plus [key] on macOS, Ctrl plus [key] elsewhere. */
internal fun command(os: DesktopOS, key: Key, shift: Boolean = false): ShortcutKeys =
    if (os.isMacOs()) {
        ShortcutKeys(key, meta = true, shift = shift)
    } else {
        ShortcutKeys(key, ctrl = true, shift = shift)
    }

/**
 * A key and its modifiers. Compose's [KeyShortcut] hides its fields, so the table keeps this
 * value to build the menu accelerator and to print it.
 */
internal data class ShortcutKeys(
    val key: Key,
    val ctrl: Boolean = false,
    val meta: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
) {
    fun toKeyShortcut(): KeyShortcut = KeyShortcut(key = key, ctrl = ctrl, meta = meta, alt = alt, shift = shift)

    /** How the shortcut is printed for [os]: ⌃⌥⇧⌘ symbols on macOS, Ctrl+Alt+Shift+Key elsewhere. */
    fun label(os: DesktopOS): String {
        val name = keyName(key, os)
        return if (os.isMacOs()) {
            buildString {
                if (ctrl) append("⌃")
                if (alt) append("⌥")
                if (shift) append("⇧")
                if (meta) append("⌘")
                append(name)
            }
        } else {
            buildList {
                if (ctrl) add("Ctrl")
                if (alt) add("Alt")
                if (shift) add("Shift")
                if (meta) add("Meta")
                add(name)
            }.joinToString("+")
        }
    }
}

private fun keyName(key: Key, os: DesktopOS): String = when (key) {
    Key.LeftBracket -> "["
    Key.RightBracket -> "]"
    Key.Comma -> ","
    Key.Enter -> if (os.isMacOs()) "↩" else "Enter"
    Key.Escape -> "Esc"
    Key.Spacebar -> "Space"
    Key.F5 -> "F5"
    Key.F6 -> "F6"
    Key.F10 -> "F10"
    Key.DirectionUp -> "↑"
    Key.DirectionDown -> "↓"
    Key.DirectionLeft -> "←"
    Key.DirectionRight -> "→"
    else -> {
        // AWT letter key codes are the ASCII capitals.
        require(key.nativeKeyCode in KeyEvent.VK_A..KeyEvent.VK_Z) { "No label for key $key" }
        Char(key.nativeKeyCode).toString()
    }
}
