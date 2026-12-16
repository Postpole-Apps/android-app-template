package com.postpole.template

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lint's HardcodedText ignores Compose, so this guards against string literals passed straight to
 * `Text(`, `contentDescription =`, `label =`, `placeholder =`, `title =` and `Toast.makeText(`.
 * Add `// non-ui-string` on the same line for a literal that is not user-visible.
 */
class HardcodedStringGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    @Test
    fun sources_haveNoHardCodedUiStrings() {
        val dirs = listOf("app/src/main/kotlin", "core/src/main/kotlin").map { File(root, it) }
        assertTrue("source dirs not found under $root", dirs.all { it.isDirectory })
        val hits = dirs.flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList().flatMap { file ->
                findHardcodedStrings(file.readText()).map { "${file.relativeTo(root).path}:${it.line}: ${it.text}" }
            }
        }
        assertTrue(
            "Hard-coded UI strings (move to strings.xml or mark with // non-ui-string):\n" + hits.joinToString("\n"),
            hits.isEmpty(),
        )
    }

    @Test
    fun scanner_reportsLiteralPassedToText() {
        val hits = findHardcodedStrings("fun A() {\n    Text(\"Hello\")\n}\n")
        assertEquals(listOf(2), hits.map { it.line })
    }

    @Test
    fun scanner_reportsOtherTriggers() {
        val src = """
            Icon(x, contentDescription = "Close")
            OutlinedTextField(label = "Name", placeholder = "Type")
            AlertDialog(title = "T")
            Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
            Text(
                text = "Multi",
            )
            Text(
                "Multi2",
            )
        """.trimIndent()
        assertEquals(listOf(1, 2, 3, 4, 5, 8), findHardcodedStrings(src).map { it.line })
    }

    @Test
    fun scanner_allowsResourceCalls() {
        val src = """
            Text(stringResource(R.string.a))
            Icon(x, contentDescription = stringResource(R.string.b))
            Text(text = pluralStringResource(R.plurals.c, 2, 2))
            Toast.makeText(context, R.string.d, Toast.LENGTH_SHORT).show()
            Text("• " + stringResource(R.string.e))
            Text(context.getString(R.string.f))
            Icon(x, contentDescription = null)
            title = title
            Text(
                stringResource(R.string.g),
            )
        """.trimIndent()
        assertTrue(findHardcodedStrings(src).isEmpty())
    }

    @Test
    fun scanner_allowsMarkedLines() {
        val src = "Text(\"debug\") // non-ui-string\n"
        assertTrue(findHardcodedStrings(src).isEmpty())
    }

    data class Hit(val line: Int, val text: String)

    companion object {
        private const val MARKER = "// non-ui-string"
        private val RESOURCE_CALL = Regex("""\b(stringResource|pluralStringResource|getString)\s*\(""")
        private val TEXT_CALL = Regex("""\bText\(""")
        private val NAMED = Regex("""\b(contentDescription|label|placeholder|title)\s*=(?!=)\s*(.*)$""")
        private val TOAST = Regex("""\bToast\.makeText\(\s*[^,]*,\s*(.*)$""")

        /** Returns each line (1-based) where a string literal is passed directly to a UI-text parameter. */
        fun findHardcodedStrings(source: String): List<Hit> {
            val lines = source.lines()
            val hits = mutableListOf<Hit>()
            lines.forEachIndexed { i, raw ->
                val trimmed = raw.trim()
                if (raw.contains(MARKER) || trimmed.startsWith("//") || trimmed.startsWith("import ")) {
                    return@forEachIndexed
                }
                val args = mutableListOf<String>()
                TEXT_CALL.findAll(raw).forEach { m ->
                    var rest = raw.substring(m.range.last + 1).trim()
                    if (rest.isEmpty()) {
                        rest = lines.drop(i + 1).firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                    }
                    args += rest.removePrefix("text").trimStart().removePrefix("=").trimStart()
                }
                NAMED.find(raw)?.groupValues?.get(2)?.let { args += it }
                TOAST.find(raw)?.groupValues?.get(1)?.let { args += it }
                // A literal that begins the argument, with no resource lookup in it, is user-visible text.
                if (args.any { it.startsWith("\"") && !RESOURCE_CALL.containsMatchIn(it) }) {
                    hits += Hit(i + 1, trimmed)
                }
            }
            return hits
        }
    }
}
