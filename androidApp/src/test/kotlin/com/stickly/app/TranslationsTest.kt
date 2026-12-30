package com.stickly.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Ни одной забытой строки: все языки держат одинаковый набор ключей, подстановок, пунктов и форм числа. */
class TranslationsTest {
    private val roots = listOf(File("../shared/src/commonMain/composeResources"), File("src/main/res"))
    private val shared = setOf("app_name", "map_attribution") // одинаковы везде

    private fun load(dir: File): Map<String, Map<String, String>> = dir.listFiles { f -> f.name.startsWith("strings") }!!.flatMap { file ->
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        (0 until root.childNodes.length).map { root.childNodes.item(it) }.filterIsInstance<Element>().map { e ->
            val items = e.getElementsByTagName("item").let { l -> (0 until l.length).map { l.item(it) as Element } }
            "${e.tagName}:${e.getAttribute("name")}" to
                if (items.isEmpty()) mapOf("" to e.textContent)
                else items.withIndex().associate { (i, x) -> x.getAttribute("quantity").ifEmpty { i.toString() } to x.textContent }
        }
    }.also { pairs -> assertEquals(pairs.size, pairs.map { it.first }.toSet().size, "повтор ключа в $dir") }.toMap()

    private fun args(text: String) = Regex("%\\d+\\$[sd]").findAll(text).map { it.value }.toSortedSet()

    @Test fun complete() {
        for (root in roots) {
            val base = load(File(root, "values")).filterKeys { it.substringAfter(':') !in shared }
            assertTrue(base.size > 30)
            for (tag in listOf("ru", "uk")) {
                val other = load(File(root, "values-$tag"))
                assertEquals(base.keys, other.keys, "$root $tag")
                for ((key, forms) in base) {
                    val translated = other.getValue(key)
                    if (key.startsWith("plurals")) {
                        assertEquals(setOf("one", "other"), forms.keys, key)
                        assertEquals(setOf("one", "few", "many", "other"), translated.keys, "$tag $key")
                    } else assertEquals(forms.keys, translated.keys, "$tag $key")
                    val expected = args(forms.values.first())
                    for (text in forms.values + translated.values) {
                        assertEquals(expected, args(text), "$tag $key: $text")
                        assertTrue(text.isNotBlank(), "$tag $key")
                    }
                }
            }
        }
    }

    @Test fun rightAlphabet() {
        for (root in roots) {
            load(File(root, "values")).forEach { (k, v) -> assertTrue(v.values.none { t -> t.any { it in 'а'..'я' || it in 'А'..'Я' } }, k) }
            load(File(root, "values-uk")).forEach { (k, v) -> assertTrue(v.values.none { t -> t.any { it in "ыэъёЫЭЪЁ" } }, k) }
            load(File(root, "values-ru")).forEach { (k, v) -> assertTrue(v.values.none { t -> t.any { it in "іїєґІЇЄҐ" } }, k) }
        }
    }
}
