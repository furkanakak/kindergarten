package app.kres.app.uitest

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Pencere ve alt sayfalar yalnız ortak bileşenlerle açılır ([app.kres.app.ui.design.KSheet], [app.kres.app.ui.design.KDialog],
 * KConfirmDialog): kapatma düğmesi, geri hareketi, Esc ve odak bırakma hepsinde aynı olsun diye. Ham Material / Compose
 * pencereleri yalnız platform penceresinde (SheetWindow.*.kt) kullanılabilir.
 */
class RawDialogUsageTest {
    private val raw = Regex("""(?<![\w.])(AlertDialog|BasicAlertDialog|ModalBottomSheet|BottomSheetScaffold|Dialog|DialogWindow|Popup)\s*\(""")
    private val allowed = Regex("""SheetWindow\.\w+\.kt""")

    @Test
    fun noRawDialogsOrSheetsOutsideTheSharedComponents() {
        val src = File("src").takeIf { it.isDirectory } ?: File("composeApp/src").takeIf { it.isDirectory }
            ?: fail("composeApp/src bulunamadı (çalışma dizini: ${File(".").absolutePath})")
        val offenders = src.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.path.contains("Test") && !allowed.matches(it.name) }
            .flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    val code = line.substringBefore("//").trimStart()
                    if (code.startsWith("*") || code.startsWith("/*")) null
                    else raw.find(code)?.let { "${file.path}:${i + 1}: ${line.trim()}" }
                }
            }
            .toList()
        assertTrue(offenders.isEmpty(), "Ham pencere / alt sayfa yerine KSheet / KDialog kullanın:\n" + offenders.joinToString("\n"))
    }
}
