package ru.tvCleaner.style.data

import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.model.DeviceClassifier
import ru.tvCleaner.style.model.TvIdentity
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ReviewReport {
    suspend fun collect(client: AdbTvClient, expected: TvIdentity): Map<String, String> {
        val live = client.readIdentity()
        check(live == expected && DeviceClassifier.isTv(DeviceClassifier.classify(live))) {
            "Телевизор изменился. Переподключитесь и повторите экспорт."
        }
        val files = linkedMapOf("television.txt" to (live.techInfo() + "\n"))
        val unavailable = mutableListOf<String>()
        val commands = mapOf(
            "processes.txt" to "ps -A -o PID,PPID,NAME",
            "packages.txt" to "pm list packages --user 0",
            "packages-disabled.txt" to "pm list packages -d --user 0",
            "features.txt" to "pm list features",
            "home-activities.txt" to "cmd package query-activities --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME",
            "display-size.txt" to "wm size",
            "display-density.txt" to "wm density"
        )
        for ((file, command) in commands) {
            val (output, status) = client.shell(command)
            if (status == 0) files[file] = output else unavailable.add(file)
        }
        check(client.readIdentity() == live) { "Телевизор изменился во время сбора отчёта." }
        if (unavailable.isNotEmpty()) files["unavailable.txt"] = unavailable.joinToString("\n", postfix = "\n")
        return files
    }

    fun write(output: OutputStream, files: Map<String, String>) {
        ZipOutputStream(output).use { zip ->
            for ((name, contents) in files) {
                if (!name.matches(Regex("[a-z-]+\\.txt"))) throw IOException("Некорректное имя файла отчёта.")
                zip.putNextEntry(ZipEntry(name))
                zip.write(contents.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }
}
