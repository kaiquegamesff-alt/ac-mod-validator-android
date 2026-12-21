package com.kaique.acmodvalidator

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class AutoFixOutput(
    val zipBytes: ByteArray,
    val fileCount: Int,
    val changes: List<String>
)

object AcdAutoFixer {
    fun buildFixedDataZip(acdBytes: ByteArray, carFolderName: String): AutoFixOutput {
        val rawFiles = AcdUnpacker.unpackAllRaw(acdBytes, carFolderName)
        if (rawFiles.keys.none { it.equals("car.ini", ignoreCase = true) }) {
            throw IllegalStateException("car.ini não encontrado com a chave '$carFolderName'. Verifique o nome exato da pasta do carro.")
        }

        val changes = mutableListOf<String>()
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, bytes) in rawFiles) {
                val lower = name.lowercase()
                var outName = "data/$name"
                var outBytes = bytes

                if (lower == "car.ini") {
                    val text = String(bytes, Charsets.UTF_8)
                    val patched = Regex("""(?im)^(VERSION\s*=\s*)extended-\S+""").replace(text) { m ->
                        changes.add("car.ini: ${m.value.trim()} → VERSION=2")
                        "${m.groupValues[1]}2"
                    }
                    outBytes = patched.toByteArray(Charsets.UTF_8)
                }

                if (lower == "flames.ini" || lower == "flame_presets.ini") {
                    outName = "data/$name.bak"
                    changes.add("$name renomeado para $name.bak")
                }

                val entry = ZipEntry(outName)
                zos.putNextEntry(entry)
                zos.write(outBytes)
                zos.closeEntry()
            }
        }

        return AutoFixOutput(baos.toByteArray(), rawFiles.size, changes)
    }
}
