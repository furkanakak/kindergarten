package app.kres.app.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Android'in ICU regex motoru, JVM'den katıdır: kaçışsız "{" yalnızca `{n}`, `{n,}` ya da `{n,m}` sayacını açabilir,
 * kaçışsız "}" de yalnızca böyle bir sayacı kapatabilir. JVM ikisine de izin verdiği için masaüstü ve sunucu testleri
 * hatayı görmez; Android'de ise desenin bulunduğu nesne hiç yüklenemez (giriş çökmesi böyle oldu: `Endpoint.pathParams`).
 * Bu test uygulamanın ve ortak modülün kaynaklarındaki her `Regex("...")` desenini bu kurala göre denetler.
 */
class AndroidRegexCompatibilityTest {

    @Test
    fun `kaynaklardaki regex desenleri Android ICU kuralina uyar`() {
        val roots = listOf("src", "../shared/src").map(::File).filter { it.isDirectory }
        assertTrue(roots.isNotEmpty(), "Kaynak klasörleri bulunamadı: ${File(".").absolutePath}")
        val patterns = roots.flatMap { root ->
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" && "Test" !in it.path }
                .flatMap { file -> regexLiterals(file.readText()).map { file.path to it } }
                .toList()
        }
        assertTrue(patterns.isNotEmpty(), "Hiç Regex deseni bulunamadı; tarama bozuk olabilir.")
        val broken = patterns.filterNot { (_, pattern) -> isIcuSafe(pattern) }
        assertEquals(emptyList(), broken, "Android'de derlenmeyecek desenler (\"}\" ve \"{\" kaçışlı yazılmalı)")
    }

    @Test
    fun `denetleyici cokmeye yol acan deseni yakalar`() {
        assertFalse(isIcuSafe("\\{([a-zA-Z]+)}"))
        assertTrue(isIcuSafe("\\{([a-zA-Z]+)\\}"))
        assertTrue(isIcuSafe("^#[0-9A-Fa-f]{6}$"))
        assertTrue(isIcuSafe("^[a-z0-9-]{1,38}$"))
        assertTrue(isIcuSafe("[{}]"))
        assertFalse(isIcuSafe("a{b}"))
    }

    /** `Regex("...")` ve `Regex("""...""")` içindeki desenler; normal dizgilerde Kotlin kaçışları çözülür. */
    private fun regexLiterals(source: String): List<String> {
        val raw = Regex("Regex\\(\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL).findAll(source).map { it.groupValues[1] }
        val plain = Regex("Regex\\(\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(source).map { unescapeKotlin(it.groupValues[1]) }
        return (raw + plain).toList()
    }

    private fun unescapeKotlin(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                append(
                    when (val c = s[i + 1]) {
                        'n' -> '\n'
                        't' -> '\t'
                        else -> c
                    },
                )
                i += 2
            } else {
                append(s[i++])
            }
        }
    }

    private val quantifier = Regex("\\{\\d+(,\\d*)?\\}")

    private fun isIcuSafe(pattern: String): Boolean {
        var i = 0
        var inClass = false
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' -> i += 2
                inClass -> {
                    if (c == ']') inClass = false
                    i++
                }
                c == '[' -> {
                    inClass = true
                    i++
                    if (i < pattern.length && pattern[i] == '^') i++
                    if (i < pattern.length && pattern[i] == ']') i++
                }
                c == '{' -> {
                    val match = quantifier.matchAt(pattern, i) ?: return false
                    i = match.range.last + 1
                }
                c == '}' -> return false
                else -> i++
            }
        }
        return true
    }
}
