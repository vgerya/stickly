package com.stickly.app.place

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import com.stickly.ui.place.LocateResult
import com.stickly.ui.place.SearchResult
import java.io.IOException
import java.util.Locale
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PlaceServicesTest {
    private val app = RuntimeEnvironment.getApplication()
    private val at = GeoPoint(55.75222, 37.61556)

    private val photon = """{"type":"FeatureCollection","features":[
        {"geometry":{"coordinates":[37.62,55.741],"type":"Point"},"properties":{"name":"Третьяковская галерея","street":"Лаврушинский переулок","housenumber":"10","city":"Москва","state":"Москва","country":"Россия","countrycode":"RU"}},
        {"geometry":{"coordinates":[37.6,55.7]},"properties":{"street":"Арбат","housenumber":"1","city":"Москва","country":"Россия","countrycode":"RU","name":null}},
        {"geometry":{},"properties":{"name":"Без точки"}},
        {"geometry":{"coordinates":[500,99]},"properties":{"name":"Не на Земле"}},
        {"geometry":{"coordinates":[2.35,48.85]},"properties":{"name":"Paris","country":"France","countrycode":"FR"}}]}"""

    @Test fun `ответ Photon разбирается, негодные записи пропускаются`() {
        assertEquals(
            listOf(
                Place("Третьяковская галерея", "Лаврушинский переулок, 10, Москва", GeoPoint(55.741, 37.62)),
                Place("Арбат, 1", "Москва", GeoPoint(55.7, 37.6)),
                Place("Paris", "France", GeoPoint(48.85, 2.35)),
            ),
            PhotonGeocoding.parse(photon, "RU"),
        )
        for (broken in listOf("", "<html>", "{}", "[]")) assertFailsWith<IOException> { PhotonGeocoding.parse(broken, "RU") }
    }

    @Test fun `Photon — не чаще раза в секунду, с представлением и без чужого языка`() = runTest {
        val calls = mutableListOf<Pair<Long, String>>()
        val geo = PhotonGeocoding("Stickly/1 (+repo)", { Locale("ru", "RU") }, { currentTime * 1_000_000 }) { url, agent ->
            assertEquals("Stickly/1 (+repo)", agent)
            calls += currentTime to url
            photon
        }
        listOf(async { geo.search("кафе & бар", at) }, async { geo.search("б", null) }).forEach { it.await() }
        assertEquals(at, geo.describe(at)?.point)
        assertEquals(3, calls.size)
        assertTrue(calls.zipWithNext().all { (a, b) -> b.first - a.first >= 1000 })
        assertContains(calls[0].second, "q=%D0%BA%D0%B0%D1%84%D0%B5+%26+%D0%B1%D0%B0%D1%80&")
        assertContains(calls[0].second, "&lat=55.75222&lon=37.61556")
        assertFalse(calls.any { "lang=" in it.second })
    }

    private class Fake(val answer: suspend () -> List<Place>) : Geocoding {
        override suspend fun search(query: String, near: GeoPoint?) = answer()
        override suspend fun describe(point: GeoPoint) = answer().firstOrNull()
    }
    private fun services(answer: suspend () -> List<Place>) =
        AndroidPlaceServices(app, LocationPermission(app), Fake(answer), LocationFinder(app, 50.milliseconds))

    @Test fun `сбой, тишина и отмена`() = runTest {
        val office = Place("Офис", point = at)
        assertEquals(SearchResult.Found(listOf(office)), services { listOf(office) }.search(" офис ", null))
        assertEquals(SearchResult.Found(emptyList()), services { error("не звать") }.search("  ", null))
        assertEquals(SearchResult.Unavailable, services { throw IOException() }.search("а", null))
        assertEquals(SearchResult.Unavailable, services { throw IllegalStateException() }.search("а", null))
        assertEquals(SearchResult.Unavailable, services { awaitCancellation() }.search("а", null))
        assertNull(services { throw IOException() }.describe(at))
        assertFailsWith<CancellationException> { services { throw CancellationException() }.search("а", null) }
    }

    @Test fun `ссылки для приложений карт`() {
        Locale.setDefault(Locale("ru", "RU")) // запятая в дробях не должна попасть в координаты
        assertEquals(
            listOf(
                "geo:55.752220,37.615560?q=55.752220,37.615560(%D0%9A%D0%B0%D1%84%D0%B5%20%26%20%D0%B1%D0%B0%D1%80%20%D1%83%20%D0%A1%D0%B0%D1%88%D0%B8%3F)",
                "https://www.google.com/maps/search/?api=1&query=55.752220%2C37.615560",
            ),
            GeoLinks.of(Place("Кафе & бар (у Саши?)", "Арбат", at)).map { it.toString() },
        )
        assertEquals("geo:0,0?q=A%23b%2C%20c%2Bd", GeoLinks.of(Place("A#b", "c+d")).first().toString())
    }

    private fun handle(scheme: String) {
        val component = android.content.ComponentName("maps", "Maps.$scheme")
        shadowOf(app.packageManager).apply {
            addActivityIfNotPresent(component)
            addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_VIEW).apply { addDataScheme(scheme); addCategory(Intent.CATEGORY_DEFAULT) })
        }
    }

    @Test fun `открывает карты, без них — браузер, без всего — false`() {
        shadowOf(app).checkActivities(true)
        val services = services { emptyList() }
        assertFalse(services.openInMaps(Place("Офис", point = at)))
        handle("https")
        assertTrue(services.openInMaps(Place("Офис", point = at)))
        assertEquals("https", shadowOf(app).nextStartedActivity.data?.scheme)
        handle("geo")
        assertTrue(services.openInMaps(Place("Офис", point = at)))
        assertEquals("geo", shadowOf(app).nextStartedActivity.data?.scheme)
    }

    @Test fun `разрешение — ответ доходит после пересоздания экрана`() = runBlocking(Dispatchers.Unconfined) {
        val permission = LocationPermission(app)
        assertFalse(permission.ensure()) // экрана нет
        var asked = 0
        val old = Any(); val new = Any()
        permission.attach(old) { asked++ }
        val first = async(start = CoroutineStart.UNDISPATCHED) { permission.ensure() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { permission.ensure() }
        assertEquals(1, asked)
        permission.attach(new) { asked++ }
        permission.detach(old, forever = false)
        assertFalse(first.isCompleted)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        permission.onAnswer()
        assertTrue(first.await() && second.await())
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val abandoned = async(start = CoroutineStart.UNDISPATCHED) { permission.ensure() }
        permission.detach(new, forever = true)
        assertFalse(abandoned.await())
    }

    private val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private fun location(ageMinutes: Int) = Location(LocationManager.NETWORK_PROVIDER).apply {
        latitude = at.lat; longitude = at.lon; accuracy = 500f; time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - ageMinutes.minutes.inWholeNanoseconds
    }

    @Test fun `где я — свежая точка, старая как запас, иначе недоступно`() = runBlocking {
        SystemClock.setCurrentTimeMillis(100_000_000)
        val shadow = shadowOf(manager)
        manager.allProviders.forEach { shadow.setProviderEnabled(it, false) }
        val finder = LocationFinder(app, 50.milliseconds)
        assertEquals(LocateResult.Unavailable, finder.find())
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        assertEquals(LocateResult.Unavailable, finder.find())
        shadow.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, location(600))
        assertEquals(LocateResult.Unavailable, finder.find())
        shadow.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, location(30))
        assertEquals(LocateResult.Here(at), finder.find())
        shadow.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, location(1))
        assertEquals(LocateResult.Here(at), finder.find())
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertEquals(LocateResult.Denied, services { emptyList() }.locate())
    }

    @Test fun `ближние не вытесняют лучшие ответы общего поиска`() {
        val here = GeoPoint(55.75, 37.61)
        val close = (1..10).map { Place("Рядом $it", point = GeoPoint(55.75 + it * 0.001, 37.61)) }
        val world = (1..10).map { Place("Нужное $it", point = GeoPoint(59.9 + it * 0.001, 30.3)) }
        val merged = SystemGeocoding.merge(here, Result.success(close.reversed()), Result.success(world)).map { it.name }
        assertEquals((1..5).map { "Рядом $it" } + (1..5).map { "Нужное $it" }, merged)
        assertEquals(world.map { it.name }, SystemGeocoding.merge(null, null, Result.success(world)).map { it.name })
    }
}
