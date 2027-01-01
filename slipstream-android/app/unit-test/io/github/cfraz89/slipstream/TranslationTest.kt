package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Every string is in every language, with the same arguments. */
class TranslationTest {
    private val app = File("../../app")

    private fun File.elements(tag: String): List<Element> =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(this).getElementsByTagName(tag)
            .let { found -> (0 until found.length).map { found.item(it) as Element } }

    /** Each translatable string in [values] by name, an array's items as several. */
    private fun strings(values: File): Map<String, List<String>> {
        val files = values.listFiles().orEmpty().toList()
        val single = files.flatMap { it.elements("string") }.map { it to listOf(it.textContent) }
        val arrays = files.flatMap { it.elements("string-array") }.map { array ->
            val items = array.getElementsByTagName("item")
            array to (0 until items.length).map { items.item(it).textContent }
        }
        return (single + arrays).filter { (element, _) -> element.getAttribute("translatable") != "false" }
            .associate { (element, texts) -> element.getAttribute("name") to texts }
    }

    private fun arguments(text: String) = ARGUMENT.findAll(text).map { it.value }.toSet()

    @Test
    fun everyStringIsTranslated() {
        val languages = File(app, "res/xml/locales_config.xml").elements("locale").map { it.getAttribute("android:name") }
        assertTrue("$languages", "es" in languages)
        for (language in languages - "en") for (module in listOf("res", "launcher/res", "ui/res")) {
            val english = strings(File(app, "$module/values"))
            val translated = strings(File(app, "$module/values-$language"))
            assertEquals("$module in $language", english.keys, translated.keys)
            for ((name, texts) in english) {
                assertEquals("$name in $language", texts.map(::arguments), translated.getValue(name).map(::arguments))
            }
        }
    }

    private companion object {
        val ARGUMENT = Regex("""%\d\$[sd]""")
    }
}
