package com.stickly.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import com.stickly.ui.place.CameraState
import com.stickly.ui.place.LocateResult
import com.stickly.ui.place.PlaceServices
import com.stickly.ui.place.SearchResult
import com.stickly.ui.theme.SticklyTheme
import kotlin.math.floor
import kotlin.math.pow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Поиск и адреса из головы и нарисованный город вместо настоящей карты: улицы двигаются вместе с камерой. */
class FakePlaces : PlaceServices {
    var online = true
    var here: LocateResult = LocateResult.Here(GeoPoint(55.7600, 37.6200))
    val searches = mutableListOf<String>()
    val described = mutableListOf<GeoPoint>()
    val opened = mutableListOf<Place>()
    var hasMapsApp = true
    var mapsCreated = 0
    /** Запрос, который отвечает, только когда разрешат, и не замечает отмены. */
    val stubborn = HashMap<String, CompletableDeferred<Unit>>()
    var addressGate: CompletableDeferred<Unit>? = null

    val all = listOf(
        Place("Стоматология «Улыбка»", "Садовая улица, 5, Москва", GeoPoint(55.7652, 37.6050)),
        Place("Стоматологическая поликлиника № 9", "Новинский бульвар, 11, Москва", GeoPoint(55.7535, 37.5829)),
        Place("Стоматолог и Ко", "проспект Мира, 101, Москва", GeoPoint(55.8106, 37.6389)),
    )

    override suspend fun search(query: String, near: GeoPoint?): SearchResult {
        searches += query
        stubborn[query]?.let { withContext(NonCancellable) { it.await() } }
        if (!online) return SearchResult.Unavailable
        return SearchResult.Found(if (query.startsWith("стом", ignoreCase = true)) all else all.filter { it.name.contains(query, true) })
    }

    override suspend fun describe(point: GeoPoint): Place? {
        described += point
        addressGate?.await()
        return if (online) Place("Тверская улица, 12", "Тверской район, Москва", point) else null
    }

    override suspend fun locate() = here

    override fun openInMaps(place: Place): Boolean { opened += place; return hasMapsApp }

    @Composable
    override fun Map(camera: CameraState, modifier: Modifier) {
        LaunchedEffect(Unit) { mapsCreated++; camera.failed = !online }
        val dark = SticklyTheme.colors.isDark
        val land = if (dark) Color(0xFF20242B) else Color(0xFFF2EFE9)
        val street = if (dark) Color(0xFF3A414D) else Color.White
        val avenue = if (dark) Color(0xFF5A5238) else Color(0xFFFBD98A)
        val block = if (dark) Color(0xFF2A2F38) else Color(0xFFE3DED6)
        val park = if (dark) Color(0xFF1F3A2B) else Color(0xFFC9E7BE)
        val water = if (dark) Color(0xFF1C3347) else Color(0xFFA9D5F2)
        Box(
            modifier.semantics { contentDescription = "Карта" }.pointerInput(camera) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun move(d: Offset, moving: Boolean) {
                        val k = degreesPerPx(camera.zoom)
                        camera.onGesture(GeoPoint(camera.center.lat + d.y * k, camera.center.lon - d.x * k * 1.8), camera.zoom, moving)
                    }
                    drag(down.id) { change -> move(change.positionChange(), true); change.consume() }
                    if (camera.moving) move(Offset.Zero, false)
                }
            },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(land)
                val k = degreesPerPx(camera.zoom)
                val cell = 118.dp.toPx()
                // Сдвиг города относительно центра экрана.
                val ox = -(camera.center.lon / (k * 1.8)).mod(cell * 8.0).toFloat()
                val oy = (camera.center.lat / k).mod(cell * 8.0).toFloat()
                rotate(-14f) {
                    for (i in -12..14) for (j in -12..14) {
                        val x = ox + size.width / 2 + i * cell
                        val y = oy + size.height / 2 - 8 * cell + j * cell
                        val kind = Math.floorMod(i * 7 + j * 5, 8)
                        if (kind == 3) drawRect(park, Offset(x, y), Size(cell, cell))
                        else for (b in 0..3) {
                            val bx = x + 12.dp.toPx() + (b % 2) * 50.dp.toPx()
                            val by = y + 12.dp.toPx() + (b / 2) * 50.dp.toPx()
                            drawRect(block, Offset(bx, by), Size((26 + kind * 2).dp.toPx(), (40 - kind * 2).dp.toPx()))
                        }
                        drawLine(street, Offset(x, y), Offset(x + cell, y), 9.dp.toPx())
                        drawLine(street, Offset(x, y), Offset(x, y + cell), 7.dp.toPx())
                        if (Math.floorMod(j, 4) == 1) drawLine(avenue, Offset(x, y), Offset(x + cell, y), 14.dp.toPx())
                        if (Math.floorMod(i, 5) == 2) drawLine(avenue, Offset(x, y), Offset(x, y + cell), 12.dp.toPx())
                    }
                }
                val bend = floor(ox / cell) * 6
                drawPath(
                    Path().apply {
                        moveTo(-50f, size.height * 0.80f + oy % cell)
                        cubicTo(size.width * 0.3f, size.height * 0.62f + bend, size.width * 0.6f, size.height * 1.02f, size.width + 60f, size.height * 0.74f)
                    },
                    water, style = Stroke(40.dp.toPx(), cap = StrokeCap.Round),
                )
            }
            Text(
                "© OpenStreetMap · демо", Modifier.align(Alignment.BottomStart).padding(6.dp),
                style = MaterialTheme.typography.labelSmall, color = if (dark) Color(0xFFD0D3DA) else Color(0xFF44474F),
            )
        }
    }

    private fun degreesPerPx(zoom: Double) = 360.0 / (512.0 * 2.0.pow(zoom)) / 2.6
}
