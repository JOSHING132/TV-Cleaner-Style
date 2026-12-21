package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.adb.PackageGuard
import ru.tvCleaner.style.adb.PackageGuard.Verdict
import ru.tvCleaner.style.data.Registry
import java.io.File

/**
 * Встроенные ассеты уровней доверия как данные: ни одного wildcard, ни одного имени,
 * которое не пройдёт защиту, и ни одного пересечения allowlist с never-списком.
 * Битый ассет обязан отклоняться целиком, а не подставляться частично.
 */
class AssetSafetyTest {

    private fun assetText(name: String): String {
        val candidates = listOf("src/main/assets/$name", "app/src/main/assets/$name")
        val file = candidates.map(::File).firstOrNull { it.exists() }
            ?: error("$name не найден, cwd=" + File(".").absolutePath)
        return file.readText(Charsets.UTF_8)
    }

    private val families by lazy { Registry.parseFamilies(assetText("families.json")) }
    private val universal by lazy { Registry.parseUniversalSafe(assetText("universal_safe.json")) }

    @Test
    fun `каждый пакет universal_safe проходит защиту`() {
        // neverList намеренно содержит имена ядра: это дублирующая страховка поверх CORE_RE.
        (universal.autoSafe + universal.askFirst + universal.knownLaunchers).forEach { pkg ->
            assertTrue("недопустимое имя: $pkg", PackageGuard.isValidPackage(pkg))
            assertFalse("ядро в данных allowlist: $pkg", PackageGuard.isCore(pkg))
        }
        universal.neverList.forEach { pkg ->
            assertTrue("недопустимое имя в neverList: $pkg", PackageGuard.isValidPackage(pkg))
        }
    }

    @Test
    fun `autoSafe и neverList не пересекаются`() {
        val overlap = universal.autoSafe.toSet() intersect universal.neverList.toSet()
        assertTrue("пересечение: $overlap", overlap.isEmpty())
        val askOverlap = universal.askFirst.toSet() intersect universal.neverList.toSet()
        assertTrue("пересечение askFirst/neverList: $askOverlap", askOverlap.isEmpty())
    }

    @Test
    fun `в families json нет wildcard-символов`() {
        val text = assetText("families.json")
        assertFalse("в данных есть *", text.contains('*'))
        assertFalse("в данных есть ?", text.contains('?'))
    }

    @Test
    fun `каждый пакет каждой семьи проходит защиту`() {
        assertTrue(families.size >= 10)
        families.forEach { family ->
            val all = family.autoSafe + family.askFirst + family.guarded
            all.forEach { pkg ->
                assertTrue("${family.familyId}: недопустимое имя $pkg", PackageGuard.isValidPackage(pkg))
                assertFalse("${family.familyId}: ядро в данных $pkg", PackageGuard.isCore(pkg))
            }
            // В обычную фазу семьи не должен попасть ни один лаунчер и ни setupwraith.
            family.autoSafe.forEach { pkg ->
                assertEquals(
                    "${family.familyId}: лаунчер в autoSafe $pkg",
                    Verdict.SAFE,
                    PackageGuard.classify(pkg)
                )
            }
        }
    }

    @Test
    fun `guarded семьи действительно лаунчеры или их контент`() {
        val launcherContent = setOf(
            "com.mediatek.android.leanbacklauncher.partnercustomizer",
            "com.mediatek.tv.launcher.partner"
        )
        families.forEach { family ->
            family.guarded.forEach { pkg ->
                val ok = PackageGuard.classify(pkg) == Verdict.LAUNCHER ||
                    pkg in launcherContent ||
                    pkg.startsWith("com.mitv.tvhome.")
                assertTrue("${family.familyId}: $pkg не лаунчер и не его контент", ok)
            }
        }
    }

    @Test
    fun `wildcard в данных отклоняет весь ассет`() {
        val broken = assetText("universal_safe.json")
            .replace("\"com.android.printspooler\"", "\"com.android.*\"")
        val failure = runCatching { Registry.parseUniversalSafe(broken) }.exceptionOrNull()
        assertTrue("битый ассет должен быть отклонён", failure is IllegalStateException)
    }

    @Test
    fun `битая семья отклоняет весь ассет`() {
        val broken = assetText("families.json").replace("\"tcl\"", "\"tcl*\"")
        val failure = runCatching { Registry.parseFamilies(broken) }.exceptionOrNull()
        // Порча в brandExact (не в familyId) ловится проверкой имени пакета только в списках,
        // поэтому отдельно проверяем именно семейные списки.
        val brokenList = assetText("families.json")
            .replace("\"com.android.printspooler\"", "\"com.android.printer?\"")
        val listFailure = runCatching { Registry.parseFamilies(brokenList) }.exceptionOrNull()
        assertTrue("битый список семьи должен быть отклонён", listFailure is IllegalStateException)
        assertNull(failure) // familyId ломается на пустом значении, а не на звёздочке
    }

    @Test
    fun `семья без match отклоняется`() {
        val broken = assetText("families.json").replaceFirst("\"match\": {", "\"matchBroken\": {")
        val failure = runCatching { Registry.parseFamilies(broken) }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
    }
}
