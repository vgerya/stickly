package com.stickly.core.phrase

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.plus

enum class PhraseRepeat { DAILY, WEEKLY, MONTHLY, YEARLY }

/** Что удалось понять из фразы. [title] — всё, что осталось, когда время и дата вычтены. */
data class Phrase(
    val title: String,
    val date: LocalDate,
    val time: LocalTime,
    val repeat: PhraseRepeat? = null,
    val interval: Int = 1,
    /** Для [PhraseRepeat.WEEKLY]: пусто — день недели даты. */
    val weekDays: Set<DayOfWeek> = emptySet(),
)

/**
 * «Завтра в 9 оплатить интернет» → дата, время и дело. По-украински, по-русски и по-английски вперемешку, без сети.
 * Понимает только однозначное: чего не понял, то остаётся в названии.
 */
object PhraseParser {
    /** null — ни даты, ни времени, ни повтора во фразе нет. */
    fun parse(text: String, now: LocalDateTime): Phrase? = Reading(stripCommand(text), now).result()

    /** «Напомни мне…», «Нагадай…», «Remind me to…» в начале — обращение, а не дело. */
    fun stripCommand(text: String): String {
        val clean = text.trim()
        return COMMAND.find(clean)?.let { clean.substring(it.range.last + 1).trim() }?.ifEmpty { null }?.replaceFirstChar { c -> c.uppercaseChar() } ?: clean
    }

    private const val L = "(?<![\\p{L}\\d])"
    private const val R = "(?![\\p{L}\\d])"
    private fun rx(body: String) = Regex("$L(?:$body)$R", RegexOption.IGNORE_CASE)

    private val COMMAND = Regex(
        "^(?:(?:пожалуйста|будь ласка|please)[, ]+)?(?:" +
            "(?:создай|добавь|поставь|сделай)(?: мне)?(?: новое)? напоминание|напомни(?:те)?(?: мне)?|" +
            "(?:створи|додай|постав|зроби)(?: мені)?(?: нове)? нагадування|нагадай(?:те)?(?: мені)?|" +
            "(?:create|add|set|make)(?: me)?(?: an?)?(?: new)? reminder|remind me" +
            ")$R[ :,.—-]*(?:(?:о том, )?(?:чтобы|что|про|о|об|щоб|що|to|that|about|for)$R(?! *\\d) *)?",
        RegexOption.IGNORE_CASE,
    )

    private val NUMBERS: Map<String, Int> = buildMap {
        listOf(
            "один одну одна один часу|першій перша одну один one an a час", "два две дві две двох другій два two", "три трёх трьох третій three",
            "четыре четырёх чотири четвертій four", "пять пяти п'ять п'ятій five", "шесть шести шість шостій six", "семь семи сім сьомій seven",
            "восемь восьми вісім восьмій eight", "девять девяти дев'ять дев'ятій nine", "десять десяти десятій ten",
            "одиннадцать одинадцять одинадцятій eleven", "двенадцать дванадцять дванадцятій twelve",
        ).forEachIndexed { i, words -> words.split(' ', '|').forEach { putIfNew(it, i + 1) } }
        listOf("пятнадцать", "п'ятнадцять", "fifteen").forEach { put(it, 15) }
        listOf("двадцать", "двадцять", "twenty").forEach { put(it, 20) }
        listOf("тридцать", "тридцять", "thirty").forEach { put(it, 30) }
        remove("час"); remove("часу")
    }

    private fun MutableMap<String, Int>.putIfNew(key: String, value: Int) { if (key !in this) put(key, value) }

    private val NUM = "(\\d{1,3}|" + NUMBERS.keys.sortedByDescending { it.length }.joinToString("|") + ")"
    private fun number(s: String): Int? = s.toIntOrNull() ?: NUMBERS[s.lowercase()]

    private val DAYS: List<Pair<DayOfWeek, String>> = listOf(
        DayOfWeek.MONDAY to "понедельник(?:ам|а)?|понеділ(?:ок|ка|кам)|mondays?",
        DayOfWeek.TUESDAY to "вторник(?:ам|а)?|вівтор(?:ок|ка|кам)|tuesdays?",
        DayOfWeek.WEDNESDAY to "сред(?:а|у|ам|ы)|серед(?:а|у|ам|и)|wednesdays?",
        DayOfWeek.THURSDAY to "четверг(?:ам|а)?|четвер(?:га|гам)?|thursdays?",
        DayOfWeek.FRIDAY to "пятниц(?:а|у|ам|ы)|п'ятниц(?:я|ю|ям|і)|fridays?",
        DayOfWeek.SATURDAY to "суббот(?:а|у|ам|ы)|субот(?:а|у|ам|и)|saturdays?",
        DayOfWeek.SUNDAY to "воскресень(?:е|я|ям)|неділ(?:я|ю|ям|і)|sundays?",
    )
    private val ANY_DAY = DAYS.joinToString("|") { it.second }
    private fun dayOf(s: String) = DAYS.first { Regex(it.second, RegexOption.IGNORE_CASE).matches(s) }.first

    private val MONTHS = listOf(
        "январ[ья]|січ(?:ень|ня)|jan(?:uary)?", "феврал[ья]|лют(?:ий|ого)|feb(?:ruary)?", "марта?|берез(?:ень|ня)|mar(?:ch)?",
        "апрел[ья]|квіт(?:ень|ня)|apr(?:il)?", "ма[йя]|трав(?:ень|ня)|may", "июн[ья]|черв(?:ень|ня)|june?", "июл[ья]|лип(?:ень|ня)|july?",
        "августа?|серп(?:ень|ня)|aug(?:ust)?", "сентябр[ья]|верес(?:ень|ня)|sep(?:t(?:ember)?)?", "октябр[ья]|жовт(?:ень|ня)|oct(?:ober)?",
        "ноябр[ья]|листопада?|nov(?:ember)?", "декабр[ья]|груд(?:ень|ня)|dec(?:ember)?",
    )
    private val ANY_MONTH = MONTHS.joinToString("|")
    private fun monthOf(s: String) = MONTHS.indexOfFirst { Regex(it, RegexOption.IGNORE_CASE).matches(s) } + 1

    private const val EVERY = "кажд(?:ый|ая|ое|ые|ую)|кожн(?:ий|а|е|і|у|ого|ої)|every|each"
    private const val U_MIN = "мин(?:ут[уы]?)?|хв(?:илин[уи]?)?|min(?:ute)?s?"
    private const val U_HOUR = "час(?:а|ов)?|год(?:ин[уи]?)?|hours?|h"
    private const val U_DAY = "день|дня|дней|дні|днів|days?"
    private const val U_WEEK = "недел[юиья]|недель|тиж(?:день|ні|нів)|weeks?"
    private const val U_MONTH = "месяц(?:а|ев)?|місяц(?:ь|і|ів)|months?"
    private const val U_YEAR = "год(?:а)?|лет|рік|роки|років|years?"

    private val WORKDAYS = rx("(?:(?:по|в|у|on|$EVERY) )?(?:будн(?:ям|и|і|ях)|рабочим дням|робочим дням|робочих днях|weekdays?)")
    private val WEEKENDS = rx("(?:по|на|в|у|on|$EVERY) (?:выходным|выходные|вихідним|вихідних|вихідні|weekends?)")
    private val EVERY_DAYS = rx("(?:(?:$EVERY|по|щотижня (?:в|у|по)|щотижня|on) (?=(?:$ANY_DAY)))((?:$ANY_DAY)(?:(?:,| и| та| і| й| and)* (?:(?:в|у|по|on) )?(?:$ANY_DAY))*)")
    private val EVERY_DAY_UK = rx("щопонеділка|щовівторка|щосереди|щочетверга|щоп'ятниці|щосуботи|щонеділі")
    private val EVERY_N = rx("(?:$EVERY)(?: $NUM)? (?:($U_DAY)|($U_WEEK)|($U_MONTH)|($U_YEAR))")
    private val EVERY_WORD = rx("(ежедневно|щодня|щоденно|daily|(?:каждое|кожного|every) (?:утро|ранку|morning)|(?:каждый|кожного|every) (?:вечер|вечора|evening|night))|(еженедельно|щотижня|weekly)|(ежемесячно|щомісяця|monthly)|(ежегодно|щороку|yearly|annually)")

    private val IN_UNITS = rx("(?:через|за|in) (?:$NUM )?(?:($U_MIN)|($U_HOUR)|($U_DAY)|($U_WEEK)|($U_MONTH))")
    private val IN_HALF_HOUR = rx("через полчаса|через пів ?години|за пів ?години|in half an hour")
    private val DAY_WORD = rx("(послезавтра|післязавтра|(?:the )?day after tomorrow)|(завтра|tomorrow)|(сегодня|сьогодні|today|tonight)")
    private val WEEKDAY = rx("(?:(?:в|во|у|on|this|в эт[уо][тй]?|у цю|у цей|до) )?(?:(следующ(?:ий|ую|ее)|наступн(?:ий|у|ого|ої)|next) )?($ANY_DAY)")
    private val DAY_MONTH = rx("(?:(?:на|on|до) )?(?:the )?(\\d{1,2})(?:-?(?:го|е|те|st|nd|rd|th))?(?: of)? ($ANY_MONTH)(?:,? (20\\d\\d)(?: (?:года|року))?)?")
    private val MONTH_DAY = rx("(?:on )?(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?) (\\d{1,2})(?:st|nd|rd|th)?(?:,? (20\\d\\d))?")
    private val NUMERIC_DATE = rx("(?:(?:на|до|on) )?(\\d{1,2})[./](\\d{1,2})(?:[./](20\\d\\d|\\d\\d))?")
    private val DAY_OF_MONTH = rx("(\\d{1,2})(?:-?(?:го|е|те))? числа")

    private const val PART = "(утра|ранку|утром|вранці|зранку|a\\.?m\\.?|in the morning)|(дня|p\\.?m\\.?|in the afternoon)|(вечера|вечора|вечером|ввечері|увечері|in the evening)|(ночи|ночі|at night)"
    private const val AT = "в|во|о|об|у|на|at"
    private val CLOCK = rx("(?:(?:$AT) )?(\\d{1,2})[:.](\\d{2})(?: ?(?:$PART))?")
    private val HOUR = rx("(?:(?:$AT) $NUM(?: (?:час(?:а|ов)?|годин[іиу]?))?(?: (\\d{2})(?: (?:$U_MIN))?)?(?: ?(?:$PART))?)")
    private val HOUR_PART = rx("(?:(?:$AT) )?$NUM(?: (?:час(?:а|ов)?|годин[іиу]?|o'clock))? ?(?:$PART)")
    private val DAY_PART = rx("(утром|вранці|зранку|(?:in the )?morning)|(в обед|в обід|днём|днем|вдень|в полдень|опівдні|at noon|(?:in the )?afternoon)|(вечером|ввечері|увечері|(?:in the )?evening|tonight)|(ночью|вночі|at night)")

    private val MORNING = LocalTime(9, 0)
    private val WORK = DayOfWeek.entries.take(5).toSet()
    private val REST = DayOfWeek.entries.drop(5).toSet()

    private class Reading(original: String, private val now: LocalDateTime) {
        private var rest = original.replace('’', '\'').replace('ʼ', '\'').replace('`', '\'')
        private var date: LocalDate? = null
        private var time: LocalTime? = null
        private var repeat: PhraseRepeat? = null
        private var interval = 1
        private var weekDays = emptySet<DayOfWeek>()

        /** Первое совпадение, которое [use] принял, вычитается из фразы. */
        private fun take(rx: Regex, use: (MatchResult) -> Boolean): Boolean {
            val m = rx.findAll(rest).firstOrNull(use) ?: return false
            rest = rest.removeRange(m.range).let { it.substring(0, m.range.first) + " " + it.substring(m.range.first) }
            return true
        }

        private fun MatchResult.has(group: Int) = groups[group] != null

        fun result(): Phrase? {
            readRepeat()
            val exact = readRelative()
            if (!exact) { readDate(); readTime() }
            if (date == null && time == null && repeat == null) return null
            val at = time ?: MORNING
            val day = date ?: firstDay(at)
            return Phrase(title(), day, at, repeat, interval, weekDays)
        }

        private fun firstDay(at: LocalTime): LocalDate {
            val today = now.date
            val from = if (today.atTime(at) > now) today else today.plus(1, DateTimeUnit.DAY)
            return if (weekDays.isEmpty()) from else (0..6).map { from.plus(it, DateTimeUnit.DAY) }.first { it.dayOfWeek in weekDays }
        }

        private fun readRepeat() {
            fun weekly(days: Set<DayOfWeek>): Boolean { repeat = PhraseRepeat.WEEKLY; weekDays = days; return true }
            fun every(kind: PhraseRepeat, n: Int = 1): Boolean { repeat = kind; interval = n.coerceIn(1, 99); return true }
            if (take(EVERY_DAYS) { m -> weekly(Regex(ANY_DAY, RegexOption.IGNORE_CASE).findAll(m.groupValues[1]).map { dayOf(it.value) }.toSet()) }) return
            if (take(EVERY_DAY_UK) { m -> weekly(setOf(DayOfWeek.entries[listOf("щопон", "щовів", "щосер", "щочет", "щоп'я", "щосуб", "щонед").indexOf(m.value.lowercase().take(5))])) }) return
            if (take(WORKDAYS) { weekly(WORK) } || take(WEEKENDS) { weekly(REST) }) return
            if (take(EVERY_N) { m ->
                    val n = if (m.has(1)) number(m.groupValues[1]) ?: 1 else 1
                    every(when { m.has(2) -> PhraseRepeat.DAILY; m.has(3) -> PhraseRepeat.WEEKLY; m.has(4) -> PhraseRepeat.MONTHLY; else -> PhraseRepeat.YEARLY }, n)
                }) return
            take(EVERY_WORD) { m ->
                val word = m.value.lowercase()
                if (word.contains("вечер") || word.contains("вечор") || word.contains("evening") || word.contains("night")) time = LocalTime(19, 0)
                every(when { m.has(1) -> PhraseRepeat.DAILY; m.has(2) -> PhraseRepeat.WEEKLY; m.has(3) -> PhraseRepeat.MONTHLY; else -> PhraseRepeat.YEARLY })
            }
        }

        /** «Через 20 минут» задаёт и дату, и время; «через неделю» — только дату. */
        private fun readRelative(): Boolean {
            fun later(minutes: Int): Boolean {
                // Местные часы без перевода стрелок: ошибка возможна лишь в ночь перевода.
                val total = now.hour * 60 + now.minute + minutes
                date = now.date.plus(total / (24 * 60), DateTimeUnit.DAY)
                time = LocalTime(total % (24 * 60) / 60, total % 60)
                return true
            }
            if (take(IN_HALF_HOUR) { later(30) }) return true
            var exact = false
            take(IN_UNITS) { m ->
                val n = if (m.has(1)) number(m.groupValues[1]) ?: return@take false else 1
                when {
                    m.has(2) -> { exact = true; later(n) }
                    m.has(3) -> { exact = true; later(n * 60) }
                    m.has(4) -> { date = now.date.plus(n, DateTimeUnit.DAY); true }
                    m.has(5) -> { date = now.date.plus(n, DateTimeUnit.WEEK); true }
                    else -> { date = now.date.plus(n, DateTimeUnit.MONTH); true }
                }
            }
            return exact
        }

        private fun readDate() {
            if (date != null) return
            val today = now.date
            fun set(day: Int, month: Int, year: Int?): Boolean {
                val value = runCatching { LocalDate(year ?: today.year, month, day) }.getOrNull() ?: return false
                // Без года — ближайшая такая дата впереди.
                date = if (year == null && value < today) runCatching { LocalDate(today.year + 1, month, day) }.getOrNull() ?: return false else value
                return true
            }
            take(DAY_WORD) { m ->
                if (m.value.lowercase() == "tonight") time = LocalTime(19, 0)
                date = today.plus(if (m.has(1)) 2 else if (m.has(2)) 1 else 0, DateTimeUnit.DAY)
                true
            } ||
                take(DAY_MONTH) { m -> set(m.groupValues[1].toInt(), monthOf(m.groupValues[2]), m.groupValues[3].toIntOrNull()) } ||
                take(MONTH_DAY) { m -> set(m.groupValues[2].toInt(), monthOf(m.groupValues[1]), m.groupValues[3].toIntOrNull()) } ||
                take(NUMERIC_DATE) { m ->
                    // «18.30» — время, а «5.01» — дата: решает номер месяца; «at 5.10» оставляем времени.
                    val before = rest.substring(0, m.range.first).trimEnd().substringAfterLast(' ').lowercase()
                    val month = m.groupValues[2].toInt()
                    if (month !in 1..12 || m.groupValues[2].length < 2 && !m.has(3) || before in setOf("в", "о", "об", "at", "у")) false
                    else set(m.groupValues[1].toInt(), month, m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it })
                } ||
                take(DAY_OF_MONTH) { m ->
                    val day = m.groupValues[1].toInt()
                    val found = (0..12).firstNotNullOfOrNull { i ->
                        val month = LocalDate(today.year, today.month, 1).plus(i, DateTimeUnit.MONTH)
                        runCatching { LocalDate(month.year, month.month.number, day) }.getOrNull()?.takeIf { it >= today }
                    }
                    if (found != null) date = found
                    found != null
                } ||
                repeat == null && take(WEEKDAY) { m ->
                    val day = dayOf(m.groupValues[2])
                    val ahead = (day.isoDayNumber - today.dayOfWeek.isoDayNumber + 7) % 7
                    val near = today.plus(if (ahead == 0) 7 else ahead, DateTimeUnit.DAY)
                    // «В следующую пятницу» — это пятница следующей недели.
                    val nextWeek = today.plus(8 - today.dayOfWeek.isoDayNumber, DateTimeUnit.DAY)
                    date = if (m.has(1)) nextWeek.plus(day.isoDayNumber - 1, DateTimeUnit.DAY) else near
                    true
                }
        }

        private fun readTime() {
            fun clock(hour: Int, minute: Int, m: MatchResult, part: Int): Boolean {
                if (hour > 24 || minute > 59) return false
                val h = when {
                    m.has(part) -> if (hour == 12 && m.groupValues[part].startsWith("a", true)) 0 else hour
                    m.has(part + 1) -> if (hour in 1..11) hour + 12 else hour
                    m.has(part + 2) -> if (hour in 1..11) hour + 12 else hour
                    m.has(part + 3) -> if (hour == 12) 0 else if (hour in 9..11) hour + 12 else hour
                    else -> hour
                } % 24
                time = LocalTime(h, minute)
                return true
            }
            val said = take(CLOCK) { m -> clock(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m, 3) } ||
                take(HOUR_PART) { m -> number(m.groupValues[1])?.let { clock(it, 0, m, 2) } ?: false } ||
                take(HOUR) { m -> number(m.groupValues[1])?.let { clock(it, m.groupValues[2].toIntOrNull() ?: 0, m, 3) } ?: false }
            // «Завтра вечером в 8»: часть дня уточняет час.
            take(DAY_PART) { m ->
                val current = time
                time = when {
                    !said || current == null -> when { m.has(1) -> MORNING; m.has(2) -> LocalTime(13, 0); m.has(3) -> LocalTime(19, 0); else -> LocalTime(23, 0) }
                    (m.has(2) || m.has(3)) && current.hour in 1..11 && !(m.has(2) && current.hour >= 9) -> LocalTime(current.hour + 12, current.minute)
                    else -> current
                }
                true
            }
        }

        private fun title(): String {
            var t = rest.replace(Regex("\\s+"), " ").replace(Regex(" ([,.;:!?])"), "$1").trim(' ', ',', '.', ';', ':', '-', '—')
            repeat(3) { t = t.replace(EDGE_START, "").replace(EDGE_END, "").trim(' ', ',', '.', ';', ':', '-', '—') }
            return t.replaceFirstChar { it.uppercaseChar() }
        }
    }

    /** Предлоги и связки, осиротевшие, когда вынули дату. «О» и «про» перед делом тоже лишние. */
    private val EDGE_START = Regex("^(?:чтобы|что|щоб|що|что бы|to|that|и|і|та|and|напомни(?:ть)?(?: мне)?|нагадай(?: мені)?|remind me)$R ?", RegexOption.IGNORE_CASE)
    private val EDGE_END = Regex(" (?:в|во|на|о|об|у|к|до|і|и|та|at|on|by|and|the|напомни(?: мне)?|нагадай(?: мені)?)$", RegexOption.IGNORE_CASE)
}
