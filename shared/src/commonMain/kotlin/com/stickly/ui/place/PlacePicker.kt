package com.stickly.ui.place

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stickly.core.model.Place
import com.stickly.res.Res
import com.stickly.res.action_back
import com.stickly.res.place_choose
import com.stickly.res.place_clear
import com.stickly.res.place_hint_approximate
import com.stickly.res.place_hint_offline
import com.stickly.res.place_hint_pan
import com.stickly.res.place_km
import com.stickly.res.place_locate
import com.stickly.res.place_locate_denied
import com.stickly.res.place_locate_failed
import com.stickly.res.place_looking
import com.stickly.res.place_m
import com.stickly.res.place_map_failed
import com.stickly.res.place_map_failed_text
import com.stickly.res.place_name
import com.stickly.res.place_nothing
import com.stickly.res.place_nothing_text
import com.stickly.res.place_offline
import com.stickly.res.place_on_map
import com.stickly.res.place_recent
import com.stickly.res.place_retry
import com.stickly.res.place_search
import com.stickly.res.place_settings
import com.stickly.res.place_search_words
import com.stickly.res.place_unnamed
import com.stickly.res.place_use_words
import com.stickly.res.place_use_words_text
import com.stickly.res.place_zoom_in
import com.stickly.res.place_zoom_out
import com.stickly.ui.components.SectionHeader
import com.stickly.ui.components.SticklyButton
import com.stickly.ui.components.SticklyButtonStyle
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val TYPING_PAUSE_MS = 400L
private const val SETTLE_PAUSE_MS = 300L
private const val ADDRESS_TIMEOUT_MS = 4_000L
/** Сначала список, потом карта под ним: к выбору результата она уже готова. */
private const val MAP_WARMUP_MS = 600L
private const val NOTICE_MS = 6_000L

/** Ошибка платформы — то же, что её «недоступно»: место словами работает всегда. */
private suspend fun <T> orElse(fallback: T, block: suspend () -> T): T {
    val result = try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { fallback }
    // Ответ на устаревший запрос не должен победить новый, даже если реализация не заметила отмены.
    currentCoroutineContext().ensureActive()
    return result
}

/**
 * Выбор места на весь экран. [services] == null — карты и поиска нет: место словами и недавние.
 * Недавнее и «Использовать «…»» выбираются сразу, найденное сначала показывается на карте.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlacePicker(services: PlaceServices?, initial: Place?, recent: List<Place>, zoneId: String, onBack: () -> Unit, onPick: (Place) -> Unit) {
    val state = rememberSaveable(
        saver = listSaver({ it.encode() }, { PlacePickerState.decode(it) ?: PlacePickerState.create(initial, recent, zoneId) }),
    ) { PlacePickerState.create(initial, recent, zoneId) }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val fieldFocus = remember { FocusRequester() }
    var notice by remember { mutableStateOf<StringResource?>(null) }
    var locating by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<SearchResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val searching = services == null || state.searching
    val query = state.query.trim()

    fun back() { if (!state.back()) onBack() }
    BackHandler { back() }
    LaunchedEffect(Unit) { if (searching) fieldFocus.requestFocus() }
    LaunchedEffect(notice) { if (notice != null) { delay(NOTICE_MS); notice = null } }

    // Новая буква отменяет прежний запрос вместе с паузой.
    LaunchedEffect(query, searching, attempt) {
        if (services == null || !searching || query.isEmpty()) { results = null; loading = false; return@LaunchedEffect }
        loading = true
        delay(TYPING_PAUSE_MS)
        results = orElse(SearchResult.Unavailable) { services.search(query, state.near) }
        loading = false
    }

    fun toMap() { focus.clearFocus(); state.toMap() }
    fun choose(place: Place) = when {
        place.point == null || services == null -> onPick(place)
        else -> { focus.clearFocus(); state.show(place) }
    }
    fun locate() {
        if (services == null || locating) return
        focus.clearFocus()
        locating = true
        scope.launch {
            try {
                when (val found = orElse(LocateResult.Unavailable) { services.locate() }) {
                    is LocateResult.Here -> { notice = null; state.showHere(found.point) }
                    LocateResult.Denied -> notice = Res.string.place_locate_denied
                    LocateResult.Unavailable -> notice = Res.string.place_locate_failed
                }
            } finally { locating = false }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        SearchField(
            state.query, { state.query = it },
            hint = stringResource(if (services == null) Res.string.place_search_words else Res.string.place_search),
            onFocus = { state.searching = true }, onBack = ::back,
            onDone = { if (services == null && query.isNotEmpty()) onPick(Place(query)) else focus.clearFocus() },
            modifier = Modifier.focusRequester(fieldFocus),
        )
        notice?.let { Notice(stringResource(it), if (it == Res.string.place_locate_denied) ({ services?.openPermissions() }) else null) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (services != null) {
                var warm by rememberSaveable { mutableStateOf(!searching) }
                // Пишут словами — карта не нужна, и сеть не трогаем. Есть что показать — готовим заранее.
                val found = (results as? SearchResult.Found)?.places?.isNotEmpty() == true
                LaunchedEffect(found, searching) { if (!searching) warm = true else if (found) { delay(MAP_WARMUP_MS); warm = true } }
                if (warm || !searching) Box(if (searching) Modifier.clearAndSetSemantics {} else Modifier) {
                    MapPane(services, state, locating, ::locate, onPick)
                }
            }
            if (searching) SearchList(
                query, loading, results, recent, state, hasMap = services != null, locating = locating,
                onWords = { onPick(Place(query)) }, onRecent = onPick, onFound = ::choose,
                onMap = ::toMap, onLocate = ::locate, onRetry = { attempt++ },
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String, onChange: (String) -> Unit, hint: String, onFocus: () -> Unit, onBack: () -> Unit, onDone: () -> Unit, modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge
    // Курсор в конце, а не перед словом, когда правят прежнее место.
    var field by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    if (field.text != query) field = TextFieldValue(query, TextRange(query.length))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SticklySpacing.screen, vertical = SticklySpacing.s)
            .clip(SticklyShapes.pill).background(SticklyTheme.colors.island).heightIn(min = 56.dp).padding(horizontal = SticklySpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack, Modifier.size(SticklySizes.touch)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(Res.string.action_back), tint = scheme.onSurface)
        }
        BasicTextField(
            field, { field = it; if (it.text != query) onChange(it.text) },
            modifier.weight(1f).onFocusChanged { if (it.isFocused) onFocus() }.semantics { contentDescription = hint },
            textStyle = style.copy(color = scheme.onSurface), singleLine = true, cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions { onDone() },
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = SticklySizes.touch), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(hint, style = style, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) IconButton({ onChange("") }, Modifier.size(SticklySizes.touch)) {
            Icon(Icons.Rounded.Close, stringResource(Res.string.place_clear), tint = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Notice(text: String, onSettings: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = SticklySpacing.screen).padding(bottom = SticklySpacing.s).clip(SticklyShapes.fab)
            .background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = SticklySpacing.l, vertical = SticklySpacing.m),
    ) {
        Text(
            text, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        if (onSettings != null) SticklyButton(stringResource(Res.string.place_settings), onSettings, style = SticklyButtonStyle.TEXT)
    }
}

@Composable
private fun SearchList(
    query: String, loading: Boolean, results: SearchResult?, recent: List<Place>, state: PlacePickerState, hasMap: Boolean, locating: Boolean,
    onWords: () -> Unit, onRecent: (Place) -> Unit, onFound: (Place) -> Unit, onMap: () -> Unit, onLocate: () -> Unit, onRetry: () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (query.isEmpty()) {
            if (hasMap) {
                item(key = "map") { PlaceRow(Icons.Rounded.Map, stringResource(Res.string.place_on_map), onClick = onMap) }
                item(key = "here") { PlaceRow(Icons.Rounded.MyLocation, stringResource(Res.string.place_locate), onClick = onLocate, busy = locating) }
            }
            if (recent.isNotEmpty()) {
                item(key = "recent") { SectionHeader(stringResource(Res.string.place_recent), Modifier.padding(horizontal = SticklySpacing.m)) }
                items(recent) { PlaceRow(Icons.Rounded.History, it.name, it.address, onClick = { onRecent(it) }) }
            }
            return@LazyColumn
        }
        item(key = "words") {
            PlaceRow(
                Icons.AutoMirrored.Rounded.ShortText, stringResource(Res.string.place_use_words, query),
                if (hasMap) stringResource(Res.string.place_use_words_text) else "", onClick = onWords, accent = true,
            )
        }
        // Недавние подходят и без сети.
        items(recent.filter { it.name.contains(query, ignoreCase = true) || it.address.contains(query, ignoreCase = true) }) {
            PlaceRow(Icons.Rounded.History, it.name, it.address, onClick = { onRecent(it) })
        }
        when {
            !hasMap -> Unit
            results is SearchResult.Found && results.places.isNotEmpty() -> items(results.places) { place ->
                val here = state.here
                val point = place.point
                PlaceRow(
                    Icons.Rounded.Place, place.name, place.address, onClick = { onFound(place) },
                    trailing = if (here != null && point != null) distanceText(here.distanceTo(point)) else null,
                )
            }
            loading -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(SticklySpacing.xl), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
            }
            results is SearchResult.Unavailable -> item(key = "offline") {
                Explanation(Res.string.place_offline, Res.string.place_hint_offline, onRetry)
            }
            results is SearchResult.Found -> item(key = "nothing") { Explanation(Res.string.place_nothing, Res.string.place_nothing_text, null) }
        }
    }
}

@Composable
private fun distanceText(meters: Double): String {
    val d = distance(meters)
    return stringResource(if (d.kilometers) Res.string.place_km else Res.string.place_m, d.value)
}

@Composable
private fun Explanation(title: StringResource, text: StringResource, onRetry: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(SticklySpacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            stringResource(text), Modifier.padding(top = SticklySpacing.xs).widthIn(max = 320.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (onRetry != null) SticklyButton(stringResource(Res.string.place_retry), onRetry, Modifier.padding(top = SticklySpacing.s), style = SticklyButtonStyle.TEXT)
    }
}

@Composable
private fun PlaceRow(
    icon: ImageVector, title: String, text: String = "", onClick: () -> Unit, trailing: String? = null, accent: Boolean = false, busy: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp)
            .padding(horizontal = SticklySpacing.xl, vertical = SticklySpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(SticklySizes.icon)) {
            if (busy) CircularProgressIndicator(strokeWidth = 2.5.dp) else Icon(icon, null, tint = if (accent) scheme.primary else scheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(SticklySpacing.l))
        Column(Modifier.weight(1f)) {
            Text(title, style = type.titleMedium, color = if (accent) scheme.primary else scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (text.isNotEmpty()) Text(text, style = type.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) Text(trailing, Modifier.padding(start = SticklySpacing.m), style = type.bodyMedium, color = scheme.onSurfaceVariant)
    }
}

/** Карта и карточка под ней (на низком окне — сбоку): атрибуция карты никогда не перекрыта. */
@Composable
private fun MapPane(services: PlaceServices, state: PlacePickerState, locating: Boolean, onLocate: () -> Unit, onPick: (Place) -> Unit) {
    val unnamed = stringResource(Res.string.place_unnamed)
    // Нажали «Выбрать», пока ищется адрес: дождёмся его и выберем сами.
    var wanted by remember { mutableStateOf(false) }
    LaunchedEffect(state.needsAddress, state.camera.center, state.camera.moving) {
        if (state.camera.moving) wanted = false
        if (state.needsAddress) {
            val point = state.camera.center
            if (!wanted) delay(SETTLE_PAUSE_MS)
            state.describe(point, orElse(null) { withTimeoutOrNull(ADDRESS_TIMEOUT_MS) { services.describe(point) } })
        }
        if (wanted && !state.needsAddress) { wanted = false; state.result(unnamed)?.let(onPick) }
    }
    val choose = { if (state.needsAddress) wanted = true else state.result(unnamed)?.let(onPick) ?: Unit }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxHeight < 420.dp && maxWidth > maxHeight * 1.3f) Row(Modifier.fillMaxSize()) {
            MapArea(services, state, locating, onLocate, Modifier.weight(1f).fillMaxHeight())
            Box(Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState())) { PlaceCard(state, wanted, choose) }
        } else Column(Modifier.fillMaxSize()) {
            MapArea(services, state, locating, onLocate, Modifier.weight(1f).fillMaxWidth())
            PlaceCard(state, wanted, choose)
        }
    }
}

@Composable
private fun MapArea(services: PlaceServices, state: PlacePickerState, locating: Boolean, onLocate: () -> Unit, modifier: Modifier) {
    val camera = state.camera
    var attempt by remember { mutableIntStateOf(0) }
    Box(modifier.clipToBounds().background(SticklyTheme.colors.inset), contentAlignment = Alignment.Center) {
        key(attempt) { services.Map(camera, Modifier.fillMaxSize()) }
        if (camera.failed) {
            Surface(Modifier.padding(SticklySpacing.xl), shape = SticklyShapes.island, color = SticklyTheme.colors.island) {
                Explanation(Res.string.place_map_failed, Res.string.place_map_failed_text) { camera.failed = false; attempt++ }
            }
        } else {
            MapPin(lifted = camera.moving)
            Column(Modifier.align(Alignment.BottomEnd).padding(SticklySpacing.m), verticalArrangement = Arrangement.spacedBy(SticklySpacing.s)) {
                MapButton(Icons.Rounded.Add, Res.string.place_zoom_in, { state.zoomBy(1.0) })
                MapButton(Icons.Rounded.Remove, Res.string.place_zoom_out, { state.zoomBy(-1.0) })
                MapButton(Icons.Rounded.MyLocation, Res.string.place_locate, onLocate, locating)
            }
        }
    }
}

@Composable
private fun MapButton(icon: ImageVector, description: StringResource, onClick: () -> Unit, busy: Boolean = false) {
    val label = stringResource(description)
    Surface(
        onClick, Modifier.size(SticklySizes.touch).semantics { contentDescription = label; role = Role.Button },
        shape = SticklyShapes.inner, color = SticklyTheme.colors.island, shadowElevation = 3.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) else Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Булавка Stickly: остриё ровно в центре карты. Пока карту ведут, приподнята, тень шире и бледнее. */
@Composable
private fun MapPin(lifted: Boolean) {
    val colors = SticklyTheme.colors
    val lift by animateFloatAsState(if (lifted) 1f else 0f)
    Box(Modifier.offset(y = (-28).dp)) {
        Canvas(Modifier.size(44.dp, 56.dp)) {
            val tip = Offset(size.width / 2, size.height)
            val w = 8.dp.toPx() + 8.dp.toPx() * lift
            drawOval(Color.Black.copy(alpha = 0.35f - 0.17f * lift), Offset(tip.x - w / 2, tip.y - w * 0.2f), Size(w, w * 0.4f))
        }
        Canvas(Modifier.size(44.dp, 56.dp).graphicsLayer { translationY = -14.dp.toPx() * lift }) {
            val tip = Offset(size.width / 2, size.height)
            val r = 15.dp.toPx()
            val head = Offset(tip.x, r + 2.dp.toPx())
            drawPath(
                Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(tip.x - 2.4.dp.toPx(), head.y); lineTo(tip.x + 2.4.dp.toPx(), head.y); close()
                },
                if (colors.isDark) Color(0xFFC9CCD6) else Color(0xFF5B5F6B),
            )
            drawCircle(Color.White, r + 2.dp.toPx(), head)
            drawCircle(colors.pin, r, head)
            drawCircle(colors.pinHighlight, r * 0.26f, head + Offset(-r * 0.32f, -r * 0.34f))
        }
    }
}

@Composable
private fun PlaceCard(state: PlacePickerState, waiting: Boolean, onChoose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(
        Modifier.fillMaxWidth().padding(SticklySpacing.screen).clip(SticklyShapes.island).background(SticklyTheme.colors.island)
            .padding(horizontal = SticklySpacing.island, vertical = SticklySpacing.l),
        verticalArrangement = Arrangement.spacedBy(SticklySpacing.m),
    ) {
        if (!state.hasPoint) {
            Text(stringResource(if (state.approximate) Res.string.place_hint_approximate else Res.string.place_hint_pan), style = type.bodyLarge, color = scheme.onSurfaceVariant)
            return@Column
        }
        val looking = state.camera.moving || state.needsAddress
        val label = stringResource(Res.string.place_name)
        val unnamed = stringResource(Res.string.place_unnamed)
        val focus = LocalFocusManager.current
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    state.name, state::rename, Modifier.weight(1f).semantics { contentDescription = label },
                    textStyle = type.titleLarge.copy(color = scheme.onSurface), cursorBrush = SolidColor(scheme.primary), maxLines = 2,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions { focus.clearFocus() },
                    decorationBox = { field ->
                        Box(Modifier.heightIn(min = 36.dp), contentAlignment = Alignment.CenterStart) {
                            if (state.name.isEmpty()) Text(unnamed, style = type.titleLarge, color = scheme.onSurfaceVariant)
                            field()
                        }
                    },
                )
                Icon(Icons.Rounded.Edit, null, Modifier.padding(start = SticklySpacing.s).size(18.dp), tint = scheme.onSurfaceVariant)
            }
            Text(
                if (looking) stringResource(Res.string.place_looking) else state.address.ifEmpty { state.described?.let(::coordinates).orEmpty() },
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = type.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        SticklyButton(
            stringResource(Res.string.place_choose), onChoose, Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Check, enabled = !state.camera.moving && !waiting,
        )
    }
}
