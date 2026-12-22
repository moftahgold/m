package ly.zadalmuslim.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern
import javax.xml.parsers.DocumentBuilderFactory

class StringResourcesParityTest {

    private val placeholderPattern: Pattern = Pattern.compile("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[a-zA-Z]")

    private fun parseStrings(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = linkedMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val name = el.attributes.getNamedItem("name").nodeValue
            map[name] = el.textContent.orEmpty()
        }
        return map
    }

    private fun parsePlurals(file: File): Map<String, Map<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("plurals")
        val map = linkedMapOf<String, Map<String, String>>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i)
            val name = el.attributes.getNamedItem("name").nodeValue
            val items = linkedMapOf<String, String>()
            val children = el.childNodes
            for (j in 0 until children.length) {
                val child = children.item(j)
                if (child.nodeName == "item") {
                    val qty = child.attributes.getNamedItem("quantity").nodeValue
                    items[qty] = child.textContent.orEmpty()
                }
            }
            map[name] = items
        }
        return map
    }

    private fun extractPlaceholders(value: String): List<String> {
        val matcher = placeholderPattern.matcher(value)
        val result = mutableListOf<String>()
        while (matcher.find()) {
            val token = matcher.group()
            if (token != "%%") result.add(token)
        }
        return result.sorted()
    }

    @Test
    fun `values, values-ar, and values-en have exact string key and format parity`() {
        val defaultFile = File("src/main/res/values/strings.xml")
        val arFile = File("src/main/res/values-ar/strings.xml")
        val enFile = File("src/main/res/values-en/strings.xml")

        assertTrue("Missing ${defaultFile.path}", defaultFile.exists())
        assertTrue("Missing ${arFile.path}", arFile.exists())
        assertTrue("Missing ${enFile.path}", enFile.exists())

        val defaultStrings = parseStrings(defaultFile)
        val arStrings = parseStrings(arFile)
        val enStrings = parseStrings(enFile)

        val missingInEn = arStrings.keys - enStrings.keys
        val extraInEn = enStrings.keys - arStrings.keys
        val missingInDefault = arStrings.keys - defaultStrings.keys
        val extraInDefault = defaultStrings.keys - arStrings.keys

        assertTrue("Keys missing in values-en: $missingInEn", missingInEn.isEmpty())
        assertTrue("Extra keys in values-en: $extraInEn", extraInEn.isEmpty())
        assertTrue("Keys missing in values: $missingInDefault", missingInDefault.isEmpty())
        assertTrue("Extra keys in values: $extraInDefault", extraInDefault.isEmpty())

        arStrings.forEach { (key, arVal) ->
            assertEquals("Default values mismatch for key '$key'", arVal, defaultStrings[key])
            val enVal = enStrings.getValue(key)
            assertEquals(
                "Format specifiers mismatch for key '$key' (ar='$arVal', en='$enVal')",
                extractPlaceholders(arVal),
                extractPlaceholders(enVal)
            )
        }
    }

    @Test
    fun `values, values-ar, and values-en have exact plurals key and format parity`() {
        val defaultPlurals = parsePlurals(File("src/main/res/values/strings.xml"))
        val arPlurals = parsePlurals(File("src/main/res/values-ar/strings.xml"))
        val enPlurals = parsePlurals(File("src/main/res/values-en/strings.xml"))

        assertEquals(arPlurals.keys, defaultPlurals.keys)
        assertEquals(arPlurals.keys, enPlurals.keys)

        arPlurals.forEach { (key, arItems) ->
            val enItems = enPlurals.getValue(key)
            assertTrue("Missing 'other' quantity in ar plural '$key'", arItems.containsKey("other"))
            assertTrue("Missing 'other' quantity in en plural '$key'", enItems.containsKey("other"))
            assertEquals(
                "Plural 'other' format specifiers mismatch for '$key'",
                extractPlaceholders(arItems.getValue("other")),
                extractPlaceholders(enItems.getValue("other"))
            )
        }
    }
}
