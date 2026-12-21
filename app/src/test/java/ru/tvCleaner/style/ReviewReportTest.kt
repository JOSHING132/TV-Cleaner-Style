package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.tvCleaner.style.data.ReviewReport
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class ReviewReportTest {
    @Test
    fun archiveKeepsEachListInItsOwnFile() {
        val files = linkedMapOf(
            "television.txt" to "model=ТВ\n",
            "processes.txt" to "1 0 init\n",
            "packages.txt" to "package:example.tv\n"
        )
        val output = ByteArrayOutputStream()
        ReviewReport.write(output, files)
        val entries = mutableMapOf<String, String>()
        ZipInputStream(output.toByteArray().inputStream()).use { archive ->
            while (true) {
                val entry = archive.nextEntry ?: break
                entries[entry.name] = archive.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertEquals(files, entries)
    }
}
