package com.postpole.template

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** One backticked token found in a doc, with where it was found. */
data class DocRef(val doc: String, val line: Int, val token: String)

/** Pure extraction of repo-file references from markdown, so it can be tested on in-memory text. */
object DocsReferences {

    /**
     * Tokens that are deliberately not files in the repo (path or bare name, exact match).
     * Keep a reason next to each entry.
     */
    val ALLOW_LIST: Set<String> = setOf(
        // Optional per-app Remote Config defaults; the template has none, the doc says "if the app has one".
        "res/xml/remote_config_defaults.xml",
        // `xx` stands for any locale code the app adds; the doc uses it as a pattern, not a real folder.
        "values-xx/strings.xml",
    )

    /** Names that exist only in a real app or on a developer machine, never in the template. */
    private val NOT_IN_TEMPLATE_NAMES = setOf("google-services.json", "local.properties")
    private val NOT_IN_TEMPLATE_SUFFIXES = listOf(".jks", ".keystore")

    private val backticked = Regex("`([^`\\n]+)`")

    /** Returns the backticked tokens in [text] that look like repo paths or `*.kt` names and are not skipped. */
    fun extract(doc: String, text: String, allowList: Set<String> = ALLOW_LIST): List<DocRef> {
        val out = mutableListOf<DocRef>()
        text.lines().forEachIndexed { index, line ->
            for (match in backticked.findAll(line)) {
                val token = match.groupValues[1].trim()
                if (isCandidate(token) && !isSkipped(token, allowList)) out += DocRef(doc, index + 1, token)
            }
        }
        return out
    }

    private fun isCandidate(token: String): Boolean {
        if (token.any { it.isWhitespace() }) return false
        val last = token.substringAfterLast('/')
        val hasExtension = last.contains('.') && !last.startsWith(".") && !last.endsWith(".")
        val isPath = token.contains('/') && hasExtension
        val isKotlinName = !token.contains('/') && last.endsWith(".kt") && last.length > 3
        return isPath || isKotlinName
    }

    private fun isSkipped(token: String, allowList: Set<String>): Boolean {
        val name = token.substringAfterLast('/')
        return token.contains('<') || token.contains('>') ||
            token.contains("://") ||
            token in allowList ||
            name in NOT_IN_TEMPLATE_NAMES ||
            NOT_IN_TEMPLATE_SUFFIXES.any { name.endsWith(it) }
    }
}

/**
 * Fails when README.md, docs/NEW_APP.md or core/README name a repo file that does not exist, so renames
 * cannot leave stale docs. Read-only. Fix the doc (or, for a token that is intentionally absent, add it to
 * [DocsReferences.ALLOW_LIST] with a reason); do not weaken the test.
 */
class DocsReferencesTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").exists() }

    private val skippedDirs = setOf(".git", "build", ".gradle", ".idea")

    private val allFileNames: Set<String> by lazy {
        root.walkTopDown()
            .onEnter { it.name !in skippedDirs }
            .filter { it.isFile }
            .map { it.name }
            .toSet()
    }

    @Test
    fun referencedFilesExist() {
        val docs = listOf("README.md", "docs/NEW_APP.md", "core/README", "core/README.md")
            .filter { File(root, it).isFile }
        assertTrue("README.md must exist", "README.md" in docs)
        val missing = docs.flatMap { doc -> DocsReferences.extract(doc, File(root, doc).readText()) }
            .filter { ref ->
                if (ref.token.contains('/')) !File(root, ref.token).exists() else ref.token !in allFileNames
            }
            .map { "${it.doc}:${it.line} references missing file `${it.token}`" }
        assertTrue("Stale doc references:\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    @Test
    fun extractsPathsAndKotlinNames() {
        val md = "intro\nSee `app/build.gradle.kts` and `TemplatePro.kt`, also `ProTriggers` and `./gradlew test`."
        assertEquals(
            listOf(DocRef("a.md", 2, "app/build.gradle.kts"), DocRef("a.md", 2, "TemplatePro.kt")),
            DocsReferences.extract("a.md", md, emptySet()),
        )
    }

    @Test
    fun skipsPlaceholders() {
        assertTrue(DocsReferences.extract("a.md", "`app/schemas/<package>/1.json`", emptySet()).isEmpty())
    }

    @Test
    fun skipsUrls() {
        assertTrue(DocsReferences.extract("a.md", "`https://example.com/a/b.html`", emptySet()).isEmpty())
    }

    @Test
    fun skipsNotInRepoFiles() {
        val md = "`app/google-services.json` `local.properties` `keys/upload.jks` `upload.jks`"
        assertTrue(DocsReferences.extract("a.md", md, emptySet()).isEmpty())
    }

    @Test
    fun skipsAllowListedTokens() {
        val md = "`res/xml/optional.xml` `docs/gone.md`"
        assertEquals(
            listOf(DocRef("a.md", 1, "docs/gone.md")),
            DocsReferences.extract("a.md", md, setOf("res/xml/optional.xml")),
        )
    }
}
