package com.stickly.ui.editor

import com.stickly.core.engine.ReminderEngine
import com.stickly.core.model.Folder
import com.stickly.core.model.Frequency
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.MonthlyMode
import com.stickly.core.model.Place
import com.stickly.core.model.PlaceTrigger
import com.stickly.core.model.Recurrence
import com.stickly.core.model.RecurrenceEnd
import com.stickly.core.model.Reminder
import com.stickly.core.model.ReminderColor
import com.stickly.core.model.ReminderSound
import com.stickly.core.model.Season
import com.stickly.core.phrase.Phrase
import com.stickly.core.phrase.PhraseParser
import com.stickly.core.phrase.PhraseRepeat
import com.stickly.core.recurrence.OccurrenceCalculator
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Чипы «Быстрое время». */
enum class QuickTime { NOW, IN_HOUR, EVENING, TOMORROW_MORNING }

/** Порядок — как в чипах «Повтор». */
enum class RepeatKind(val frequency: Frequency?) {
    NONE(null), DAILY(Frequency.DAILY), WEEKLY(Frequency.WEEKLY), MONTHLY(Frequency.MONTHLY), YEARLY(Frequency.YEARLY), DATES(null)
}

/** Что пользователь выбрал для месяца; конкретный день недели и номер вычисляются от даты начала. */
enum class MonthlyChoice { DAY_OF_MONTH, NTH_WEEKDAY, LAST_WEEKDAY }

/** Порядок — как в сегментах «Закончить». */
enum class EndKind { NEVER, UNTIL, COUNT }

/** Единицы «Повесить заранее → Другое». */
enum class LeadUnit(val minutes: Int) {
    MINUTES(1), HOURS(60), DAYS(24 * 60);

    companion object {
        const val MAX_AMOUNT = 999
        /** Самая крупная единица, в которой [minutes] — целое число. */
        fun of(minutes: Int): LeadUnit = entries.last { minutes % it.minutes == 0 && minutes >= it.minutes || it == MINUTES }
    }
}

/**
 * Черновик редактора: всё, что видно на экране, и правила его изменения. Неизменяемый, без Compose и без часов.
 * Настройки скрытых режимов (дни недели, конец, «заранее») не теряются при переключении туда и обратно.
 */
data class EditorState(
    val title: String = "",
    val notes: String = "",
    val color: ReminderColor = ReminderColor.CORAL,
    /** Дата начала. В режиме [RepeatKind.DATES] — самая ранняя из [dates]. */
    val date: LocalDate,
    val time: LocalTime,
    val allDay: Boolean = false,
    val leadMinutes: Int = 0,
    /** Подсвеченный чип; снимается правкой даты или времени. */
    val quick: QuickTime? = null,
    val repeat: RepeatKind = RepeatKind.NONE,
    val interval: Int = 1,
    val weekDays: Set<DayOfWeek> = setOf(date.dayOfWeek),
    val monthly: MonthlyChoice = MonthlyChoice.DAY_OF_MONTH,
    val dates: Set<LocalDate> = setOf(date),
    val end: EndKind = EndKind.NEVER,
    /** null — пользователь ещё не выбирал, действует [untilDate] по умолчанию. */
    val until: LocalDate? = null,
    val count: Int = DEFAULT_COUNT,
    /** null — «Без группы». */
    val folderId: Long? = null,
    /** Цвет выбран руками (или был у сохранённого): группа его уже не меняет. */
    val colorChosen: Boolean = false,
    val place: Place? = null,
    /** Повторять только в период [season], каждый год. */
    val seasonal: Boolean = false,
    /** null — ещё не выбирали, действует [seasonMonths] по умолчанию. */
    val season: Season? = null,
    /** null — как в настройках. */
    val sound: ReminderSound? = null,
    /** 0 — звенеть один раз. */
    val nagMinutes: Int = 0,
    val photos: List<String> = emptyList(),
    val placeTrigger: PlaceTrigger? = null,
) {
    val canSave: Boolean get() = title.isNotBlank() && !seasonEmpty

    /** Полгода, начиная с месяца даты начала. */
    val seasonMonths: Season get() = season ?: date.month.number.let { Season(it, (it + 4) % 12 + 1) }

    /** Например, раз в полгода с июня — в период «сентябрь–апрель» попадёт только декабрь, а «январь–апрель» пуст. */
    val seasonEmpty: Boolean
        get() = rule(RecurrenceEnd.Never)?.let { it.season != null && OccurrenceCalculator.firstOnOrAfter(date, it, date) == null } ?: false

    /** Разобранная фраза: дата, время и повтор вместо выбранных раньше. */
    fun withPhrase(phrase: Phrase): EditorState {
        val moved = copy(
            time = phrase.time, date = phrase.date, allDay = false, quick = null,
            weekDays = phrase.weekDays.ifEmpty { setOf(phrase.date.dayOfWeek) },
        ).withTitle(phrase.title)
        val kind = when (phrase.repeat) {
            null -> return moved.copy(repeat = RepeatKind.NONE)
            PhraseRepeat.DAILY -> RepeatKind.DAILY
            PhraseRepeat.WEEKLY -> RepeatKind.WEEKLY
            PhraseRepeat.MONTHLY -> RepeatKind.MONTHLY
            PhraseRepeat.YEARLY -> RepeatKind.YEARLY
        }
        return moved.copy(repeat = kind, interval = phrase.interval.coerceIn(INTERVAL_RANGE), monthly = MonthlyChoice.DAY_OF_MONTH, end = EndKind.NEVER)
    }

    /** Присланное из другого приложения или сказанное вслух. */
    fun withText(text: String, now: LocalDateTime): EditorState {
        val phrase = PhraseParser.parse(text, now)?.takeIf { it.title.isNotEmpty() }
        return if (phrase != null) withPhrase(phrase) else withTitle(PhraseParser.stripCommand(text))
    }

    /** Срок здесь — страховка. Если его не трогали, отодвигаем на неделю: иначе он сработал бы раньше прихода. */
    fun withPlaceTrigger(value: PlaceTrigger?, untouched: Boolean, today: LocalDate): EditorState {
        val next = copy(placeTrigger = value)
        return if (value != null && placeTrigger == null && untouched && repeat == RepeatKind.NONE) {
            next.moveTo(today.plus(7, DateTimeUnit.DAY)).copy(time = MORNING, quick = null)
        } else next
    }

    fun withTitle(text: String) = copy(title = text.replace('\n', ' ').limited(MAX_TITLE))
    fun withNotes(text: String) = copy(notes = text.limited(MAX_NOTES))
    fun withColor(value: ReminderColor) = copy(color = value, colorChosen = true)

    /** Пока цвет не выбирали, он следует за группой. */
    fun withFolder(folder: Folder?) = copy(
        folderId = folder?.id,
        color = if (colorChosen) color else folder?.color ?: ReminderColor.CORAL,
    )

    fun withTime(value: LocalTime) = if (value == time) this else copy(time = value, quick = null)

    fun withDate(value: LocalDate) = if (value == date) this else moveTo(value).copy(quick = null)

    private fun moveTo(value: LocalDate) = copy(
        date = value,
        // День недели, который никто не трогал, следует за датой.
        weekDays = if (weekDays == setOf(date.dayOfWeek)) setOf(value.dayOfWeek) else weekDays,
    )

    /** Чип задаёт дату и время. В «Выбранных датах» день добавляется к набору, а не стирает его. */
    fun withQuick(option: QuickTime, now: Instant, zone: TimeZone): EditorState {
        val current = now.toLocalDateTime(zone)
        val target = when (option) {
            QuickTime.NOW -> current
            QuickTime.IN_HOUR -> (now + 1.hours).toLocalDateTime(zone)
            QuickTime.EVENING -> LocalDateTime(current.date, EVENING)
            QuickTime.TOMORROW_MORNING -> LocalDateTime(current.date.plus(1, DateTimeUnit.DAY), MORNING)
        }
        val moved = if (repeat == RepeatKind.DATES) withDates(dates + target.date) else moveTo(target.date)
        return moved.copy(time = target.time.toMinutes(), allDay = false, quick = option)
    }

    fun withRepeat(kind: RepeatKind) = when {
        kind == repeat -> this
        kind == RepeatKind.DATES -> copy(repeat = kind, dates = if (date in dates) dates.filter { it >= date }.toSet() else setOf(date))
        else -> copy(repeat = kind)
    }

    fun withInterval(value: Int) = copy(interval = value.coerceIn(INTERVAL_RANGE))
    fun withCount(value: Int) = copy(count = value.coerceIn(COUNT_RANGE))
    fun withUntil(value: LocalDate) = copy(until = maxOf(value, firstOccurrence))

    /** Последний оставшийся день снять нельзя. */
    fun toggleWeekDay(day: DayOfWeek): EditorState {
        val next = if (day in weekDays) weekDays - day else weekDays + day
        return if (next.isEmpty()) this else copy(weekDays = next)
    }

    /** Последнюю оставшуюся дату убрать нельзя. */
    fun toggleDate(value: LocalDate): EditorState {
        val next = if (value in dates) dates - value else dates + value
        return if (next.isEmpty()) this else withDates(next).copy(quick = null)
    }

    private fun withDates(value: Set<LocalDate>) = moveTo(value.min()).copy(dates = value)

    /** Варианты «Месяц» для даты начала; число есть всегда. */
    val monthlyOptions: List<Pair<MonthlyChoice, MonthlyMode>>
        get() = buildList {
            add(MonthlyChoice.DAY_OF_MONTH to MonthlyMode.DayOfMonth)
            if (date.day <= 28) add(MonthlyChoice.NTH_WEEKDAY to MonthlyMode.NthWeekday((date.day - 1) / 7 + 1, date.dayOfWeek))
            if (date.day + 7 > date.daysInMonth()) add(MonthlyChoice.LAST_WEEKDAY to MonthlyMode.NthWeekday(-1, date.dayOfWeek))
        }

    /**
     * Действующий вариант. Выбор [monthly] помнится, даже если для этой даты его нет:
     * «пятого вторника» не бывает — это последний, а не последний вторник — всегда какой-то по счёту.
     */
    val monthlyIndex: Int
        get() {
            val options = monthlyOptions
            val exact = options.indexOfFirst { it.first == monthly }
            return if (exact >= 0) exact else options.lastIndex
        }

    /** Дата первого повторения: может быть позже [date], если её день недели не выбран. */
    val firstOccurrence: LocalDate
        get() = OccurrenceCalculator.firstOnOrAfter(date, rule(RecurrenceEnd.Never), date) ?: date

    /** Конец «до даты»: никогда не раньше первого повторения. */
    val untilDate: LocalDate
        get() {
            val value = until ?: when (repeat) {
                RepeatKind.WEEKLY -> date.plus(3, DateTimeUnit.MONTH)
                RepeatKind.MONTHLY -> date.plus(1, DateTimeUnit.YEAR)
                RepeatKind.YEARLY -> date.plus(5, DateTimeUnit.YEAR)
                else -> date.plus(1, DateTimeUnit.MONTH)
            }
            return maxOf(value, firstOccurrence)
        }

    private fun rule(end: RecurrenceEnd): Recurrence.Rule? = repeat.frequency?.let { frequency ->
        Recurrence.Rule(
            frequency = frequency,
            interval = interval,
            weekDays = if (frequency == Frequency.WEEKLY) weekDays else emptySet(),
            monthlyMode = if (frequency == Frequency.MONTHLY) monthlyOptions[monthlyIndex].second else MonthlyMode.DayOfMonth,
            end = end,
            season = seasonMonths.takeIf { seasonal && frequency != Frequency.YEARLY },
        )
    }

    val recurrence: Recurrence?
        get() = if (repeat == RepeatKind.DATES) Recurrence.Dates(dates) else rule(
            when (end) {
                EndKind.NEVER -> RecurrenceEnd.Never
                EndKind.UNTIL -> RecurrenceEnd.Until(untilDate)
                EndKind.COUNT -> RecurrenceEnd.Count(count)
            },
        )

    /** Напоминание для сохранения. [original] — то, что сейчас в базе; null — новое. */
    fun toReminder(original: Reminder?, now: Instant): Reminder {
        val built = recurrence
        return Reminder(
            id = original?.id ?: 0,
            title = title.trim(),
            notes = notes.trim(),
            color = color,
            startDate = date,
            time = time,
            allDay = allDay,
            leadMinutes = if (allDay) 0 else leadMinutes,
            // Нетронутое правило возвращаем как было, чтобы другая запись того же не сбросила прогресс.
            recurrence = if (original != null && built == from(original).recurrence) original.recurrence else built,
            next = original?.next,
            snoozedUntil = original?.snoozedUntil,
            createdAt = original?.createdAt ?: now,
            folderId = folderId,
            place = place,
            sound = sound,
            nagMinutes = nagMinutes,
            photos = photos,
            placeTrigger = placeTrigger.takeIf { place?.point != null },
            origin = original?.origin,
        )
    }

    /** Есть ли что терять при выходе. Переключили и вернули обратно — изменений нет. */
    fun differsFrom(baseline: EditorState): Boolean = toReminder(null, EPOCH) != baseline.toReminder(null, EPOCH)

    /** Что получится после сохранения прямо сейчас. */
    fun preview(original: Reminder?, now: Instant, zone: TimeZone): Reminder =
        ReminderEngine.schedule(toReminder(original, now), original, now, zone)

    /** Для сохранения черновика при повороте и гибели процесса. */
    fun encode(): List<String> = listOf(
        title, notes, color.name, date.toString(), time.toString(), allDay.toString(), leadMinutes.toString(),
        quick?.name.orEmpty(), repeat.name, interval.toString(), weekDays.joinToString(",") { it.name }, monthly.name,
        dates.joinToString(","), end.name, until?.toString().orEmpty(), count.toString(),
        folderId?.toString().orEmpty(), colorChosen.toString(),
        place?.name.orEmpty(), place?.address.orEmpty(), place?.point?.lat?.toString().orEmpty(), place?.point?.lon?.toString().orEmpty(),
        seasonal.toString(), season?.from?.toString().orEmpty(), season?.to?.toString().orEmpty(),
        season?.fromDay?.toString().orEmpty(), season?.toDay?.toString().orEmpty(),
        sound?.encode().orEmpty(), nagMinutes.toString(), photos.joinToString(","), placeTrigger?.name.orEmpty(),
    )

    companion object {
        const val MAX_TITLE = 200
        const val MAX_NOTES = 2000
        const val DEFAULT_COUNT = 10
        val INTERVAL_RANGE = 1..99
        val COUNT_RANGE = 1..999
        val LEAD_OPTIONS = listOf(0, 10, 30, 60, 24 * 60)
        val NAG_OPTIONS = listOf(0, 5, 10, 15, 30, 60)
        private val MORNING = LocalTime(9, 0)
        private val EVENING = LocalTime(19, 0)
        private val EPOCH = Instant.fromEpochSeconds(0)

        /**
         * Новое напоминание: ближайший целый час не раньше чем через 15 минут, поздно вечером — завтра в 09:00.
         * Для другого дня, выбранного в календаре, — в 09:00.
         */
        fun new(now: Instant, zone: TimeZone, initialDate: LocalDate? = null): EditorState {
            val today = now.toLocalDateTime(zone).date
            if (initialDate != null && initialDate != today) return EditorState(date = initialDate, time = MORNING)
            val soon = (now + 15.minutes).toLocalDateTime(zone)
            val hour = if (soon.minute == 0 && soon.second == 0 && soon.nanosecond == 0) soon.hour else soon.hour + 1
            return if (soon.date != today || hour > 23) EditorState(date = today.plus(1, DateTimeUnit.DAY), time = MORNING)
            else EditorState(date = today, time = LocalTime(hour, 0))
        }

        fun from(reminder: Reminder): EditorState {
            val start = reminder.startDate
            val base = EditorState(
                title = reminder.title, notes = reminder.notes, color = reminder.color,
                date = start, time = reminder.time, allDay = reminder.allDay, leadMinutes = reminder.leadMinutes,
                folderId = reminder.folderId, colorChosen = true, place = reminder.place, sound = reminder.sound,
                nagMinutes = reminder.nagMinutes, photos = reminder.photos, placeTrigger = reminder.placeTrigger,
            )
            return when (val r = reminder.recurrence) {
                null -> base
                is Recurrence.Dates -> base.copy(repeat = RepeatKind.DATES, dates = r.dates.filter { it > start }.toSet() + start)
                is Recurrence.Rule -> base.copy(
                    repeat = RepeatKind.entries.first { it.frequency == r.frequency },
                    interval = r.interval.coerceIn(INTERVAL_RANGE),
                    weekDays = if (r.frequency == Frequency.WEEKLY) r.weekDays.ifEmpty { setOf(start.dayOfWeek) } else setOf(start.dayOfWeek),
                    monthly = when (val mode = r.monthlyMode) {
                        MonthlyMode.DayOfMonth -> MonthlyChoice.DAY_OF_MONTH
                        is MonthlyMode.NthWeekday -> if (mode.ordinal in 1..4) MonthlyChoice.NTH_WEEKDAY else MonthlyChoice.LAST_WEEKDAY
                    },
                    end = when (r.end) {
                        RecurrenceEnd.Never -> EndKind.NEVER
                        is RecurrenceEnd.Until -> EndKind.UNTIL
                        is RecurrenceEnd.Count -> EndKind.COUNT
                    },
                    until = (r.end as? RecurrenceEnd.Until)?.date,
                    count = (r.end as? RecurrenceEnd.Count)?.times?.coerceIn(COUNT_RANGE) ?: DEFAULT_COUNT,
                    seasonal = r.season != null, season = r.season,
                )
            }
        }

        fun quickOptions(now: LocalDateTime): List<QuickTime> =
            QuickTime.entries.filter { it != QuickTime.EVENING || now.time < EVENING }

        private fun place(parts: List<String>): Place? {
            val name = parts.getOrNull(0)?.ifEmpty { null } ?: return null
            val lat = parts.getOrNull(2)?.toDoubleOrNull()
            val lon = parts.getOrNull(3)?.toDoubleOrNull()
            return Place(name, parts.getOrNull(1).orEmpty(), if (lat != null && lon != null) GeoPoint(lat, lon) else null)
        }

        /** null — сохранено другой версией приложения. */
        fun decode(parts: List<String>): EditorState? = try {
            EditorState(
                title = parts[0], notes = parts[1], color = ReminderColor.valueOf(parts[2]),
                date = LocalDate.parse(parts[3]), time = LocalTime.parse(parts[4]), allDay = parts[5].toBoolean(),
                leadMinutes = parts[6].toInt(), quick = parts[7].ifEmpty { null }?.let(QuickTime::valueOf),
                repeat = RepeatKind.valueOf(parts[8]), interval = parts[9].toInt(),
                weekDays = parts[10].split(',').map(DayOfWeek::valueOf).toSet(), monthly = MonthlyChoice.valueOf(parts[11]),
                dates = parts[12].split(',').map { LocalDate.parse(it) }.toSet(), end = EndKind.valueOf(parts[13]),
                until = parts[14].ifEmpty { null }?.let { LocalDate.parse(it) }, count = parts[15].toInt(),
                // Группы и цвета нет в черновике версии 1.0, места — в 1.1.
                folderId = parts.getOrNull(16)?.toLongOrNull(), colorChosen = parts.getOrNull(17)?.toBoolean() ?: true,
                place = place(parts.drop(18)),
                // Периода года нет в черновике до 1.3.
                seasonal = parts.getOrNull(22).toBoolean(),
                season = parts.getOrNull(23)?.toIntOrNull()?.let { from ->
                    parts.getOrNull(24)?.toIntOrNull()?.let { to ->
                        Season(from, to, parts.getOrNull(25)?.toIntOrNull() ?: 1, parts.getOrNull(26)?.toIntOrNull() ?: Season.daysIn(to))
                    }
                },
                sound = ReminderSound.decode(parts.getOrNull(27)),
                nagMinutes = parts.getOrNull(28)?.toIntOrNull() ?: 0,
                photos = parts.getOrNull(29)?.split(',')?.filter { it.isNotEmpty() }.orEmpty(),
                placeTrigger = PlaceTrigger.entries.firstOrNull { it.name == parts.getOrNull(30) },
            )
        } catch (_: IllegalArgumentException) { null } catch (_: IndexOutOfBoundsException) { null }
    }
}

private fun LocalTime.toMinutes() = LocalTime(hour, minute)

private fun LocalDate.daysInMonth(): Int =
    LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day

/** Обрезает, не разрывая эмодзи пополам. */
private fun String.limited(max: Int): String = when {
    length <= max -> this
    this[max - 1].isHighSurrogate() -> take(max - 1)
    else -> take(max)
}
