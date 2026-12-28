package com.stickly.ui.format

/** Ссылка в тексте: где стоит и что открывать. [url] всегда начинается с http:// или https://. */
data class TextLink(val start: Int, val end: Int, val url: String)

private val Candidate = Regex("""(?:https?://|www\.)[^\s<>"«»„“”]+""", RegexOption.IGNORE_CASE)
private const val TRAILING = ".,;:!?…'’*"

/**
 * Ссылки http, https и www. по порядку. Другие схемы не распознаются намеренно: заметка — не место для `intent:` и `file:`.
 * Знаки препинания в конце фразы и непарная закрывающая скобка в ссылку не входят, парные скобки — входят.
 */
fun findLinks(text: String): List<TextLink> = Candidate.findAll(text).mapNotNull { match ->
    val start = match.range.first
    // «awww.ru» и «почта@www.ru» — не ссылки.
    if (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] in "@/.-_")) return@mapNotNull null
    val raw = trimmed(match.value)
    val host = raw.substringAfter("://", raw).substringBefore('/').substringBefore('?').substringBefore('#')
    val named = if (raw.startsWith("www.", ignoreCase = true)) host.drop(4) else host
    if (named.none { it.isLetterOrDigit() }) return@mapNotNull null
    val url = if (raw.startsWith("www.", ignoreCase = true)) "https://$raw"
    else raw.substringBefore("://").lowercase() + "://" + raw.substringAfter("://")
    TextLink(start, start + raw.length, url)
}.toList()

private fun trimmed(value: String): String {
    var s = value
    while (s.isNotEmpty()) {
        val last = s.last()
        val unpaired = (last == ')' && s.count { it == ')' } > s.count { it == '(' }) ||
            (last == ']' && s.count { it == ']' } > s.count { it == '[' })
        if (last in TRAILING || unpaired) s = s.dropLast(1) else break
    }
    return s
}

/** Коротко для чипа: без схемы, www. и косой черты в конце. */
fun linkLabel(url: String): String = url.substringAfter("://").removePrefix("www.").trimEnd('/')
