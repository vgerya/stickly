package com.stickly.ui.format

import kotlin.test.Test
import kotlin.test.assertEquals

class LinksTest {
    private fun urls(text: String) = findLinks(text).map { it.url }

    @Test fun findsUsualLinks() {
        assertEquals(listOf("https://example.com/a?b=1#c", "http://a.ru"), urls("см. https://example.com/a?b=1#c и http://a.ru"))
        assertEquals(listOf("https://www.site.ru/x"), urls("www.site.ru/x"))
        assertEquals(listOf("https://Site.ru"), urls("HTTPS://Site.ru"))
    }

    @Test fun positionsPointAtText() {
        val text = "вот www.site.ru, да"
        val link = findLinks(text).single()
        assertEquals("www.site.ru", text.substring(link.start, link.end))
    }

    @Test fun punctuationStaysOutside() {
        assertEquals(listOf("https://a.ru/x"), urls("Там https://a.ru/x."))
        assertEquals(listOf("https://a.ru/x"), urls("Точно https://a.ru/x?!"))
        assertEquals(listOf("https://a.ru"), urls("«https://a.ru»"))
        assertEquals(listOf("https://a.ru/x"), urls("(https://a.ru/x), дальше"))
        assertEquals(listOf("https://a.ru/x"), urls("[https://a.ru/x]"))
    }

    @Test fun bracketsAndCyrillicStayInside() {
        assertEquals(listOf("https://ru.wikipedia.org/wiki/Лук_(растение)"), urls("https://ru.wikipedia.org/wiki/Лук_(растение)"))
        assertEquals(listOf("https://ru.wikipedia.org/wiki/Лук_(растение)"), urls("(https://ru.wikipedia.org/wiki/Лук_(растение))."))
        assertEquals(listOf("https://пример.рф/путь"), urls("https://пример.рф/путь"))
    }

    @Test fun otherSchemesAndNoiseAreIgnored() {
        listOf(
            "javascript:alert(1)", "intent://scan/#Intent;end", "file:///etc/passwd", "tel:123", "mailto:a@b.ru", "content://x",
            "awww.ru", "a@www.ru", "https://", "www.", "http://...", "xhttps://a.ru", "просто текст",
        ).forEach { assertEquals(emptyList(), urls(it), it) }
    }

    @Test fun labelIsShort() {
        assertEquals("site.ru/x", linkLabel("https://www.site.ru/x/"))
    }
}
