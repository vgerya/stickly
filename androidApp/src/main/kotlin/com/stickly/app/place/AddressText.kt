package com.stickly.app.place

import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place

/** Адрес по частям, одинаковый для Geocoder и Photon. */
data class RawAddress(
    /** Название объекта, а у Geocoder часто просто номер дома или plus-код. */
    val feature: String? = null,
    val street: String? = null,
    val house: String? = null,
    val district: String? = null,
    val city: String? = null,
    val region: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val point: GeoPoint,
)

/** Собирает название и вторую строку без повторов и машинного мусора. */
object AddressText {
    private val PLUS_CODE = Regex("(?i)\\b[23456789CFGHJMPQRVWX]{2,8}\\+[23456789CFGHJMPQRVWX]{2,3}\\b")
    private val HOUSE = Regex("\\d[\\d\\p{L}/\\-\\s]{0,7}")
    private val UNNAMED = Regex("(?i)unnamed( road| street)?|[Бб]езымянн\\S*( \\S+)?|[Бб]ез названия|[Бб]езіменн\\S*( \\S+)?|[Бб]ез назви")

    /** [homeCountry] — страна устройства (ISO): в своей стране её название лишнее. null — показать нечего. */
    fun place(raw: RawAddress, homeCountry: String?): Place? {
        val street = tidy(raw.street)
        val house = tidy(raw.house)
        val streetLine = when {
            street == null -> null
            house == null || street.endsWith(" $house") -> street
            else -> "$street, $house"
        }
        val feature = tidy(raw.feature)?.takeUnless { it == house || HOUSE.matches(it) }
            // «Тверская улица 5» и «5 Main St» — тот же адрес другими словами.
            ?.takeUnless { street != null && it.contains(street, ignoreCase = true) && it.any(Char::isDigit) == (house != null) }
        val abroad = homeCountry == null || !raw.countryCode.equals(homeCountry, ignoreCase = true)
        val parts = listOfNotNull(
            feature, streetLine, tidy(raw.district), tidy(raw.city), tidy(raw.region),
            tidy(raw.country).takeIf { abroad },
        ).fold(emptyList<String>()) { seen, part ->
            if (seen.any { it.equals(part, ignoreCase = true) }) seen else seen + part
        }
        val name = parts.firstOrNull() ?: tidy(raw.country) ?: return null
        // Район внутри города мешает читать, если есть улица.
        val rest = parts.drop(1).filterNot { it == tidy(raw.district) && streetLine != null && tidy(raw.city) != null }
        return Place.clean(Place(name, rest.joinToString(", "), raw.point))
    }

    /** Найденное несколькими запросами — без двойников. */
    fun distinct(places: List<Place>): List<Place> = places.fold(emptyList()) { seen, place ->
        val twin = seen.any {
            it.name.equals(place.name, ignoreCase = true) && (it.address.equals(place.address, ignoreCase = true) || near(it, place))
        }
        if (twin) seen else seen + place
    }

    private fun near(a: Place, b: Place): Boolean {
        val from = a.point ?: return false
        return b.point?.let { from.distanceTo(it) < SAME_METERS } == true
    }

    private fun tidy(text: String?): String? = text?.replace(PLUS_CODE, "")?.trim(' ', ',')?.replace(Regex("\\s+"), " ")
        ?.takeIf { it.isNotEmpty() && !UNNAMED.matches(it) }

    private const val SAME_METERS = 50.0
}
