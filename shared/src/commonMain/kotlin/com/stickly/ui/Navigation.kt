package com.stickly.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.datetime.LocalDate

internal enum class Tab { LIST, CALENDAR }

/** Экран поверх вкладок. [key] уникален: по нему хранятся черновик и ViewModel экрана. */
internal sealed interface Overlay {
    val key: Int

    data class Editor(override val key: Int, val reminderId: Long?, val date: LocalDate?) : Overlay
    data class Settings(override val key: Int) : Overlay
}

/** Лист поверх любого экрана. [editorKey] — редактор, из которого его открыли: после выбора он закроется. */
internal data class Sheet(val kind: Kind, val reminderId: Long, val editorKey: Int? = null) {
    enum class Kind { ACTIONS, SNOOZE }
}

@Stable
internal class Navigator(tab: Tab = Tab.LIST, stack: List<Overlay> = emptyList(), sheet: Sheet? = null, private var lastKey: Int = 0) {
    var tab by mutableStateOf(tab)
    var stack by mutableStateOf(stack)
        private set
    var sheet by mutableStateOf(sheet)

    val top: Overlay? get() = stack.lastOrNull()

    /** Второе быстрое нажатие не открывает тот же экран дважды. */
    fun openEditor(reminderId: Long?, date: LocalDate? = null) {
        val current = top
        if (current is Overlay.Editor && current.reminderId == reminderId) return
        stack = stack + Overlay.Editor(++lastKey, reminderId, date)
    }

    fun openSettings() {
        if (top !is Overlay.Settings) stack = stack + Overlay.Settings(++lastKey)
    }

    /** Закрывает именно этот экран: запоздавшее «закрыть» не заденет другой. */
    fun close(key: Int) { stack = stack.filterNot { it.key == key } }

    /** Лист закрывается, только если его не успели сменить другим. */
    fun dismiss(shown: Sheet) { if (sheet == shown) sheet = null }

    companion object {
        val Saver: Saver<Navigator, Any> = Saver(
            save = { nav ->
                buildList {
                    add(nav.tab.name)
                    add(nav.lastKey.toString())
                    add(nav.sheet?.let { "${it.kind.name}:${it.reminderId}:${it.editorKey ?: ""}" }.orEmpty())
                    nav.stack.forEach {
                        add(when (it) {
                            is Overlay.Settings -> "S:${it.key}"
                            is Overlay.Editor -> "E:${it.key}:${it.reminderId ?: ""}:${it.date ?: ""}"
                        })
                    }
                }.joinToString("|")
            },
            restore = { saved ->
                val parts = (saved as String).split("|")
                Navigator(
                    tab = Tab.valueOf(parts[0]),
                    lastKey = parts[1].toInt(),
                    sheet = parts[2].takeIf { it.isNotEmpty() }?.split(":")?.let { (kind, id, editor) ->
                        Sheet(Sheet.Kind.valueOf(kind), id.toLong(), editor.toIntOrNull())
                    },
                    stack = parts.drop(3).map { item ->
                        val p = item.split(":")
                        if (p[0] == "S") Overlay.Settings(p[1].toInt())
                        else Overlay.Editor(p[1].toInt(), p[2].toLongOrNull(), p[3].takeIf { it.isNotEmpty() }?.let(LocalDate::parse))
                    },
                )
            },
        )
    }
}

@Composable
internal fun rememberNavigator(): Navigator = rememberSaveable(saver = Navigator.Saver) { Navigator() }
