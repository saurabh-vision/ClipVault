package com.clipvault.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.util.regex.Pattern
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationConsistencyTest {

    private val fmtPattern = Pattern.compile("(%(\\d+\\$)?[a-zA-Z%])")

    private fun findResFile(subpath: String): File {
        val candidates = listOf(
            File("src/main/res", subpath),
            File("app/src/main/res", subpath),
            File("../app/src/main/res", subpath),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Resource file not found: $subpath. Checked: $candidates")
    }

    private data class ParsedStrings(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>,
    )

    private fun parseStrings(file: File): ParsedStrings {
        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(file)
        val root = doc.documentElement

        val stringsMap = mutableMapOf<String, String>()
        val stringNodes = root.getElementsByTagName("string")
        for (i in 0 until stringNodes.length) {
            val element = stringNodes.item(i) as Element
            val name = element.getAttribute("name")
            val text = element.textContent ?: ""
            stringsMap[name] = text
        }

        val pluralsMap = mutableMapOf<String, MutableMap<String, String>>()
        val pluralsNodes = root.getElementsByTagName("plurals")
        for (i in 0 until pluralsNodes.length) {
            val plElement = pluralsNodes.item(i) as Element
            val plName = plElement.getAttribute("name")
            val itemNodes = plElement.getElementsByTagName("item")
            val quantities = mutableMapOf<String, String>()
            for (j in 0 until itemNodes.length) {
                val itemEl = itemNodes.item(j) as Element
                val qty = itemEl.getAttribute("quantity")
                quantities[qty] = itemEl.textContent ?: ""
            }
            pluralsMap[plName] = quantities
        }

        return ParsedStrings(stringsMap, pluralsMap)
    }

    private fun extractPlaceholders(text: String): List<String> {
        val matcher = fmtPattern.matcher(text)
        val list = mutableListOf<String>()
        while (matcher.find()) {
            list.add(matcher.group())
        }
        return list
    }

    @Test
    fun `hindi translations have identical keys to english`() {
        val en = parseStrings(findResFile("values/strings.xml"))
        val hi = parseStrings(findResFile("values-hi/strings.xml"))

        assertEquals("String keys count must match", en.strings.keys, hi.strings.keys)
        assertEquals("Plurals keys count must match", en.plurals.keys, hi.plurals.keys)
    }

    @Test
    fun `translations have no empty values`() {
        val hi = parseStrings(findResFile("values-hi/strings.xml"))

        for ((key, value) in hi.strings) {
            assertFalse("Hindi string '$key' should not be blank", value.isBlank())
        }
    }

    @Test
    fun `placeholders match across translations`() {
        val en = parseStrings(findResFile("values/strings.xml"))
        val hi = parseStrings(findResFile("values-hi/strings.xml"))

        for ((key, enText) in en.strings) {
            val enFmt = extractPlaceholders(enText)
            val hiFmt = extractPlaceholders(hi.strings[key] ?: "")

            assertEquals("Placeholder count in Hindi for '$key' must match English", enFmt.size, hiFmt.size)
        }
    }
}

