package ly.zadalmuslim.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guardrail test ensuring localized native alarm and muezzin UI files do not re-introduce
 * hardcoded Arabic UI string literals outside strings.xml.
 */
class HardcodedArabicStringsTest {

    private val arabicRegex = Regex("[\\u0600-\\u06FF]")

    private val enforcedFiles = listOf(
        "src/main/java/ly/zadalmuslim/app/nativealarm/DailySyncWorker.kt",
        "src/main/java/ly/zadalmuslim/app/nativealarm/FloatingBubbleService.kt",
        "src/main/java/ly/zadalmuslim/app/nativealarm/AdhanAlarmActivity.kt",
        "src/main/java/ly/zadalmuslim/app/ui/screens/SettingsMuezzinComponents.kt",
        "src/main/java/ly/zadalmuslim/app/ui/components/OemBatteryGuideDialog.kt",
        "src/main/java/ly/zadalmuslim/app/ui/components/LocationFailureComponents.kt",
        "src/main/java/ly/zadalmuslim/app/ui/components/AppNavigationComponents.kt",
        "src/main/java/ly/zadalmuslim/app/ui/components/AudioAttributionComponents.kt"
    )

    @Test
    fun `enforced files contain no hardcoded Arabic UI literals`() {
        val violations = mutableListOf<String>()
        enforcedFiles.forEach { relPath ->
            val file = File(relPath)
            assertTrue("Expected source file at ${file.path}", file.exists())
            file.readLines(Charsets.UTF_8).forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                if (arabicRegex.containsMatchIn(trimmed)) {
                    violations.add("${relPath}:${idx + 1}: $trimmed")
                }
            }
        }
        assertTrue(
            "Found hardcoded Arabic literals that should live in strings.xml:\n" + violations.joinToString("\n"),
            violations.isEmpty()
        )
    }
}
