package com.stickly.ui.place

import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place

/** Откуда начать показ карты. */
data class StartPoint(val point: GeoPoint, val zoom: Double)

const val STREET_ZOOM = 16.0
/** Район: столько и знает приблизительная геолокация. */
internal const val AREA_ZOOM = 13.0
private const val DISTRICT_ZOOM = 13.0
private const val CITY_ZOOM = 10.0

/**
 * Выбранное место → последнее недавнее с точкой → крупный город часового пояса → часть света → весь мир.
 * Геолокацию ради этого не спрашиваем.
 */
fun startPoint(chosen: Place?, recent: List<Place>, zoneId: String): StartPoint {
    chosen?.point?.let { return StartPoint(it, STREET_ZOOM) }
    recent.firstNotNullOfOrNull { it.point }?.let { return StartPoint(it, DISTRICT_ZOOM) }
    Cities[zoneId]?.let { (lat, lon) -> return StartPoint(GeoPoint(lat, lon), CITY_ZOOM) }
    return Regions[zoneId.substringBefore('/')] ?: StartPoint(GeoPoint(30.0, 20.0), 1.0)
}

private val Regions = mapOf(
    "Europe" to StartPoint(GeoPoint(51.0, 15.0), 3.5),
    "Asia" to StartPoint(GeoPoint(40.0, 85.0), 2.5),
    "Africa" to StartPoint(GeoPoint(5.0, 20.0), 2.5),
    "America" to StartPoint(GeoPoint(20.0, -90.0), 2.0),
    "Australia" to StartPoint(GeoPoint(-26.0, 134.0), 3.0),
)

private val Cities: Map<String, Pair<Double, Double>> = mapOf(
    "Europe/Moscow" to (55.7558 to 37.6173),
    "Europe/Kaliningrad" to (54.7104 to 20.4522),
    "Europe/Samara" to (53.1959 to 50.1002),
    "Europe/Saratov" to (51.5336 to 46.0343),
    "Europe/Volgograd" to (48.7080 to 44.5133),
    "Europe/Astrakhan" to (46.3497 to 48.0408),
    "Europe/Ulyanovsk" to (54.3142 to 48.4031),
    "Europe/Kirov" to (58.6036 to 49.6680),
    "Asia/Yekaterinburg" to (56.8389 to 60.6057),
    "Asia/Omsk" to (54.9885 to 73.3242),
    "Asia/Novosibirsk" to (55.0302 to 82.9204),
    "Asia/Barnaul" to (53.3548 to 83.7698),
    "Asia/Tomsk" to (56.4846 to 84.9476),
    "Asia/Novokuznetsk" to (53.7596 to 87.1216),
    "Asia/Krasnoyarsk" to (56.0106 to 92.8526),
    "Asia/Irkutsk" to (52.2870 to 104.3050),
    "Asia/Chita" to (52.0340 to 113.4994),
    "Asia/Yakutsk" to (62.0272 to 129.7319),
    "Asia/Vladivostok" to (43.1155 to 131.8855),
    "Asia/Sakhalin" to (46.9591 to 142.7380),
    "Asia/Magadan" to (59.5682 to 150.8085),
    "Asia/Kamchatka" to (53.0241 to 158.6433),
    "Europe/Kyiv" to (50.4501 to 30.5234),
    "Europe/Kiev" to (50.4501 to 30.5234),
    "Europe/Minsk" to (53.9006 to 27.5590),
    "Europe/Chisinau" to (47.0105 to 28.8638),
    "Europe/Riga" to (56.9496 to 24.1052),
    "Europe/Vilnius" to (54.6872 to 25.2797),
    "Europe/Tallinn" to (59.4370 to 24.7536),
    "Asia/Tbilisi" to (41.7151 to 44.8271),
    "Asia/Yerevan" to (40.1792 to 44.4991),
    "Asia/Baku" to (40.4093 to 49.8671),
    "Asia/Almaty" to (43.2389 to 76.8897),
    "Asia/Tashkent" to (41.2995 to 69.2401),
    "Asia/Bishkek" to (42.8746 to 74.5698),
    "Asia/Dushanbe" to (38.5598 to 68.7870),
    "Asia/Ashgabat" to (37.9601 to 58.3261),
    "Europe/Warsaw" to (52.2297 to 21.0122),
    "Europe/Prague" to (50.0755 to 14.4378),
    "Europe/Berlin" to (52.5200 to 13.4050),
    "Europe/Vienna" to (48.2082 to 16.3738),
    "Europe/Budapest" to (47.4979 to 19.0402),
    "Europe/Belgrade" to (44.7866 to 20.4489),
    "Europe/Bucharest" to (44.4268 to 26.1025),
    "Europe/Sofia" to (42.6977 to 23.3219),
    "Europe/Athens" to (37.9838 to 23.7275),
    "Europe/Istanbul" to (41.0082 to 28.9784),
    "Europe/Rome" to (41.9028 to 12.4964),
    "Europe/Madrid" to (40.4168 to -3.7038),
    "Europe/Lisbon" to (38.7223 to -9.1393),
    "Europe/Paris" to (48.8566 to 2.3522),
    "Europe/Amsterdam" to (52.3676 to 4.9041),
    "Europe/Brussels" to (50.8503 to 4.3517),
    "Europe/Zurich" to (47.3769 to 8.5417),
    "Europe/London" to (51.5074 to -0.1278),
    "Europe/Dublin" to (53.3498 to -6.2603),
    "Europe/Oslo" to (59.9139 to 10.7522),
    "Europe/Stockholm" to (59.3293 to 18.0686),
    "Europe/Copenhagen" to (55.6761 to 12.5683),
    "Europe/Helsinki" to (60.1699 to 24.9384),
    "Asia/Nicosia" to (35.1856 to 33.3823),
    "Asia/Jerusalem" to (32.0853 to 34.7818),
    "Asia/Dubai" to (25.2048 to 55.2708),
    "Asia/Bangkok" to (13.7563 to 100.5018),
    "Asia/Ho_Chi_Minh" to (10.8231 to 106.6297),
    "Asia/Kolkata" to (28.6139 to 77.2090),
    "Asia/Singapore" to (1.3521 to 103.8198),
    "Asia/Shanghai" to (31.2304 to 121.4737),
    "Asia/Tokyo" to (35.6762 to 139.6503),
    "Asia/Seoul" to (37.5665 to 126.9780),
    "Africa/Cairo" to (30.0444 to 31.2357),
    "America/New_York" to (40.7128 to -74.0060),
    "America/Chicago" to (41.8781 to -87.6298),
    "America/Denver" to (39.7392 to -104.9903),
    "America/Los_Angeles" to (34.0522 to -118.2437),
    "America/Toronto" to (43.6532 to -79.3832),
    "America/Sao_Paulo" to (-23.5505 to -46.6333),
    "America/Argentina/Buenos_Aires" to (-34.6037 to -58.3816),
    "Australia/Sydney" to (-33.8688 to 151.2093),
)
