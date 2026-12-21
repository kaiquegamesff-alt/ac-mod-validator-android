package com.kaique.acmodvalidator

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.github.junrar.Archive
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

enum class ValidationStatus { OK, WARN, ERROR }

data class ValidationResult(
    val fileName: String,
    val modKind: String,
    val status: ValidationStatus,
    val totalEntries: Int,
    val totalBytes: Long,
    val packedDataAcd: Boolean,
    val errors: List<String>,
    val warnings: List<String>,
    val info: List<String>
)

object ModValidator {
    private const val MAX_TEXT_BYTES = 256 * 1024
    private const val MAX_ACD_BYTES = 4 * 1024 * 1024

    fun validateArchive(context: Context, uri: Uri): ValidationResult {
        val displayName = queryDisplayName(context, uri) ?: "mod.zip"
        val lowerName = displayName.lowercase()
        val entries = LinkedHashMap<String, Long>()
        val textFiles = LinkedHashMap<String, String>()
        var acdBytes: ByteArray? = null
        var acdPath: String? = null
        var totalSize = 0L
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val info = mutableListOf<String>()

        fun handleEntry(rawName: String, declaredSize: Long, reader: () -> InputStream?) {
            val norm = rawName.replace('\\', '/').trimStart('/')
            val lower = norm.lowercase()

            if (lower.endsWith("data.acd") && acdBytes == null) {
                val input = reader()
                val bytes = if (input != null) readCapped(input, MAX_ACD_BYTES) else null
                if (bytes != null) {
                    acdBytes = bytes
                    acdPath = norm
                    entries[norm] = bytes.size.toLong()
                    totalSize += bytes.size
                } else {
                    warnings.add("data.acd maior que 4 MB — leitura interna ignorada.")
                    entries[norm] = if (declaredSize >= 0) declaredSize else 0L
                }
            } else if (isInterestingText(lower)) {
                val input = reader()
                val bytes = if (input != null) readCapped(input, MAX_TEXT_BYTES) else null
                if (bytes != null) {
                    textFiles[lower] = String(bytes, Charsets.UTF_8)
                    entries[norm] = bytes.size.toLong()
                    totalSize += bytes.size
                } else {
                    warnings.add("Arquivo texto muito grande (>256 KB): $norm")
                    entries[norm] = if (declaredSize >= 0) declaredSize else 0L
                }
            } else {
                val sz = if (declaredSize >= 0) declaredSize else {
                    val input = reader()
                    if (input != null) skipCount(input) else 0L
                }
                entries[norm] = sz
                totalSize += sz
            }
        }

        try {
            when {
                lowerName.endsWith(".7z") -> {
                    val tmp = copyToTemp(context, uri, "scan_", ".7z")
                    try {
                        SevenZFile.Builder().setFile(tmp).get().use { sz ->
                            var entry = sz.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory) {
                                    handleEntry(entry.name, entry.size) { sz.getInputStream(entry) }
                                }
                                entry = sz.nextEntry
                            }
                        }
                    } finally {
                        tmp.delete()
                    }
                }

                lowerName.endsWith(".rar") -> {
                    val tmp = copyToTemp(context, uri, "scan_", ".rar")
                    try {
                        if (isRar5(tmp)) {
                            return fail(
                                displayName,
                                "Arquivo no formato RAR5 detectado. Esta versão suporta .zip, .7z e .rar (RAR4). Converta para .zip ou .7z no ZArchiver para validar."
                            )
                        }
                        Archive(tmp).use { rar ->
                            var header = rar.nextFileHeader()
                            while (header != null) {
                                if (!header.isDirectory) {
                                    val name = header.fileNameW.ifBlank { header.fileNameString }
                                    val sz = header.fullUnpackSize
                                    handleEntry(name, sz) {
                                        val baos = ByteArrayOutputStream()
                                        rar.extractFile(header, baos)
                                        baos.toByteArray().inputStream()
                                    }
                                }
                                header = rar.nextFileHeader()
                            }
                        }
                    } finally {
                        tmp.delete()
                    }
                }

                else -> {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: return fail(displayName, "Não foi possível abrir o arquivo selecionado.")
                    stream.use { raw ->
                        ZipInputStream(raw.buffered()).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory) {
                                    handleEntry(entry.name, entry.size) { zis }
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            return fail(
                displayName,
                "Arquivo corrompido ou ilegível: ${e.message ?: e.javaClass.simpleName}",
                entries.size,
                totalSize
            )
        }

        if (entries.isEmpty()) {
            return fail(displayName, "O arquivo está vazio.")
        }

        val prefix = findRootPrefix(entries.keys)
        val relEntries = LinkedHashMap<String, Long>()
        for ((k, v) in entries) {
            val rel = if (prefix.isNotEmpty() && k.startsWith(prefix)) k.removePrefix(prefix) else k
            relEntries[rel] = v
        }

        val relLower = relEntries.keys.map { it.lowercase() }.toSet()
        val kind = detectKind(relLower)

        when (kind) {
            "car" -> validateCar(displayName, prefix, relEntries, textFiles, acdBytes, acdPath, errors, warnings, info)
            "track" -> validateTrack(prefix, relEntries, errors, warnings, info)
            else -> warnings.add("Não foi possível identificar se é carro ou pista (estrutura fora do padrão AC).")
        }

        val status = when {
            errors.isNotEmpty() -> ValidationStatus.ERROR
            warnings.isNotEmpty() -> ValidationStatus.WARN
            else -> ValidationStatus.OK
        }

        return ValidationResult(
            fileName = displayName,
            modKind = when (kind) {
                "car" -> "Carro"
                "track" -> "Pista"
                else -> "Desconhecido"
            },
            status = status,
            totalEntries = entries.size,
            totalBytes = totalSize,
            packedDataAcd = acdBytes != null,
            errors = errors,
            warnings = warnings,
            info = info
        )
    }

    private fun copyToTemp(context: Context, uri: Uri, prefix: String, suffix: String): File {
        val tmp = File.createTempFile(prefix, suffix, context.cacheDir)
        context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        } ?: throw IllegalStateException("Não foi possível ler o arquivo selecionado.")
        return tmp
    }

    private fun isRar5(file: File): Boolean {
        val magic = ByteArray(8)
        val read = file.inputStream().use { it.read(magic) }
        return read == 8 &&
            magic[0] == 0x52.toByte() && magic[1] == 0x61.toByte() &&
            magic[2] == 0x72.toByte() && magic[3] == 0x21.toByte() &&
            magic[4] == 0x1A.toByte() && magic[5] == 0x07.toByte() &&
            magic[6] == 0x01.toByte() && magic[7] == 0x00.toByte()
    }

    private fun validateCar(
        archiveName: String,
        prefix: String,
        relEntries: Map<String, Long>,
        textFiles: Map<String, String>,
        acdBytes: ByteArray?,
        acdPath: String?,
        errors: MutableList<String>,
        warnings: MutableList<String>,
        info: MutableList<String>
    ) {
        val lowerMap = relEntries.keys.associateBy { it.lowercase() }
        val carFolder = inferCarFolderName(prefix, acdPath, archiveName)
        info.add("Nome da pasta detectado: $carFolder")

        val rootKn5 = relEntries.keys.filter { it.lowercase().endsWith(".kn5") && !it.contains('/') }
        if (rootKn5.isEmpty()) {
            val anyKn5 = relEntries.keys.filter { it.lowercase().endsWith(".kn5") }
            if (anyKn5.isNotEmpty()) {
                warnings.add("Nenhum .kn5 na raiz — encontrados em subpastas: ${anyKn5.take(4).joinToString()}")
            } else {
                errors.add("Modelo 3D (.kn5) ausente.")
            }
        } else {
            info.add("Modelo .kn5 principal: ${rootKn5.joinToString()}")
        }

        // Check sfx/*.bank matches car folder name (prevents resetMultVolume crash)
        val banks = relEntries.keys.filter {
            val l = it.lowercase()
            l.startsWith("sfx/") && l.endsWith(".bank")
        }
        if (banks.isEmpty()) {
            warnings.add("Sem arquivo de som (.bank) em sfx/.")
        } else {
            val bankNames = banks.map { it.substringAfterLast('/').removeSuffix(".bank").removeSuffix(".BANK") }
            info.add("Som FMOD (.bank): ${bankNames.joinToString()}")
            if (bankNames.none { it.equals(carFolder, ignoreCase = true) }) {
                warnings.add("Nome da pasta ('$carFolder') difere do .bank (${bankNames.joinToString()}) — use o nome do .bank na pasta content/cars/ para evitar crash de áudio.")
            }
        }

        val skins = relEntries.keys
            .filter { it.lowercase().startsWith("skins/") && it.count { c -> c == '/' } >= 2 }
            .map { it.split('/')[1] }
            .toSortedSet()
        if (skins.isEmpty()) {
            warnings.add("Nenhuma pasta de skin encontrada em skins/.")
        } else {
            info.add("Skins detectadas: ${skins.size} (${skins.take(5).joinToString()})")
        }

        if ("ui/ui_car.json" !in lowerMap) warnings.add("Falta ui/ui_car.json.")
        if ("animations/steer.ksanim" !in lowerMap) warnings.add("Falta animations/steer.ksanim.")

        val iniMap = LinkedHashMap<String, String>()
        if (acdBytes != null) {
            info.add("data.acd encontrado (${acdBytes.size / 1024} KB). Tentando descompactar como '$carFolder'...")
            try {
                val unpacked = AcdUnpacker.unpack(acdBytes, carFolder)
                if (unpacked.containsKey("car.ini")) {
                    iniMap.putAll(unpacked)
                    info.add("data.acd descompactado em memória (${unpacked.size} arquivos texto lidos).")
                } else {
                    warnings.add("data.acd lido, mas car.ini não abriu com a chave '$carFolder' (verifique o nome real da pasta do carro).")
                }
            } catch (e: Exception) {
                warnings.add("Não foi possível inspecionar data.acd: ${e.message}")
            }
        } else {
            for ((path, content) in textFiles) {
                val rel = if (prefix.isNotEmpty() && path.startsWith(prefix.lowercase())) {
                    path.removePrefix(prefix.lowercase())
                } else path
                if (rel.startsWith("data/") && rel.indexOf('/', 5) == -1) {
                    iniMap[rel.removePrefix("data/")] = content
                }
            }
        }

        if (iniMap.isNotEmpty()) {
            val carIni = iniMap["car.ini"]
            if (carIni != null) {
                val ver = getIniValue(carIni, "HEADER", "VERSION")
                if (ver != null && ver.contains("extended", ignoreCase = true)) {
                    errors.add("car.ini usa VERSION=$ver (CSP). No AC 1.16.3 puro, mude para VERSION=2.")
                } else if (ver != null) {
                    info.add("car.ini [HEADER] VERSION=$ver")
                }
                checkRequired(carIni, "car.ini", "BASIC", listOf("GRAPHICS_OFFSET", "GRAPHICS_PITCH_ROTATION"), errors, warnings, false)
            } else {
                errors.add("Falta data/car.ini.")
            }

            iniMap["drivetrain.ini"]?.let {
                checkRequired(it, "drivetrain.ini", "GEARBOX", listOf("CHANGE_DN_TIME"), errors, warnings, false)
            } ?: errors.add("Falta data/drivetrain.ini.")

            iniMap["driver3d.ini"]?.let {
                checkRequired(it, "driver3d.ini", "MODEL", listOf("NAME"), errors, warnings, true)
                checkRequired(it, "driver3d.ini", "STEER_ANIMATION", listOf("LOCK"), errors, warnings, false)
            } ?: errors.add("Falta data/driver3d.ini.")

            if (iniMap.containsKey("flames.ini") || iniMap.containsKey("flame_presets.ini")) {
                warnings.add("Contém flames.ini/flame_presets.ini — se der erro 'Flash textures are missing', renomeie para .bak.")
            }
        }
    }

    private fun validateTrack(
        prefix: String,
        relEntries: Map<String, Long>,
        errors: MutableList<String>,
        warnings: MutableList<String>,
        info: MutableList<String>
    ) {
        val lowerMap = relEntries.keys.associateBy { it.lowercase() }
        val trackFolder = prefix.trimEnd('/').substringAfterLast('/')
        if (trackFolder.isNotEmpty()) info.add("Pasta da pista: $trackFolder")

        // Detect layouts from models_<layout>.ini
        val layoutNames = relEntries.keys
            .filter { !it.contains('/') && it.lowercase().startsWith("models_") && it.lowercase().endsWith(".ini") }
            .map { it.removePrefix("models_").removePrefix("MODELS_").removeSuffix(".ini").removeSuffix(".INI") }
            .sorted()

        if (layoutNames.isNotEmpty()) {
            info.add("Layouts detectados (CONFIG_TRACK=): ${layoutNames.joinToString(", ")}")
        }

        val hasRootModels = "models.ini" in lowerMap
        if (!hasRootModels && layoutNames.isEmpty()) {
            warnings.add("Sem models.ini na raiz (ok se houver apenas 1 .kn5 com o nome da pasta).")
        } else if (hasRootModels) {
            info.add("models.ini encontrado na raiz.")
        }

        // Check surfaces.ini (root or inside layout folders)
        val hasRootSurfaces = "data/surfaces.ini" in lowerMap
        val layoutSurfaces = layoutNames.filter { "${it.lowercase()}/data/surfaces.ini" in lowerMap }
        if (!hasRootSurfaces && layoutSurfaces.isEmpty()) {
            errors.add("Falta data/surfaces.ini (causa erro SURFACE NOT FOUND).")
        } else {
            info.add("data/surfaces.ini ok.")
        }

        // Check fast_lane.ai (root or inside layout folders)
        val fastLaneKey = "ai/fast_lane.ai"
        val layoutFastLanes = layoutNames.filter { "${it.lowercase()}/ai/fast_lane.ai" in lowerMap }
        if (fastLaneKey !in lowerMap && layoutFastLanes.isEmpty()) {
            warnings.add("Falta ai/fast_lane.ai (comprimento da pista pode aparecer como 0).")
        } else if (fastLaneKey in lowerMap && (relEntries[lowerMap[fastLaneKey]] ?: 0L) == 0L) {
            errors.add("ai/fast_lane.ai está com 0 bytes (vazio).")
        } else {
            info.add("ai/fast_lane.ai ok.")
        }

        val hasPitLane = "ai/pit_lane.ai" in lowerMap || layoutNames.any { "${it.lowercase()}/ai/pit_lane.ai" in lowerMap }
        if (!hasPitLane) {
            warnings.add("Sem ai/pit_lane.ai (normal em pistas pequenas/drift).")
        }

        val hasUiTrack = "ui/ui_track.json" in lowerMap || layoutNames.any { "ui/${it.lowercase()}/ui_track.json" in lowerMap }
        if (!hasUiTrack) {
            warnings.add("Sem ui/ui_track.json (não impede de rodar via race.ini).")
        }
    }

    private fun checkRequired(
        raw: String,
        fileName: String,
        section: String,
        keys: List<String>,
        errors: MutableList<String>,
        warnings: MutableList<String>,
        missingKeyIsError: Boolean
    ) {
        if (!hasIniSection(raw, section)) {
            errors.add("$fileName: falta a seção [$section].")
            return
        }
        for (k in keys) {
            val v = getIniValue(raw, section, k)
            if (v.isNullOrBlank()) {
                val target = if (missingKeyIsError) errors else warnings
                target.add("$fileName: falta ou está vazia a chave [$section] $k.")
            }
        }
    }

    private fun hasIniSection(raw: String, section: String): Boolean {
        val target = "[${section.lowercase()}]"
        return raw.lineSequence().any { it.trim().lowercase() == target }
    }

    private fun getIniValue(raw: String, section: String, key: String): String? {
        var inSec = false
        val targetSec = "[${section.lowercase()}]"
        val targetKey = key.lowercase()
        for (line in raw.lineSequence()) {
            val clean = line.substringBefore(';').substringBefore("//").trim()
            if (clean.isEmpty()) continue
            if (clean.startsWith('[') && clean.endsWith(']')) {
                inSec = clean.lowercase() == targetSec
                continue
            }
            if (inSec && clean.contains('=')) {
                val k = clean.substringBefore('=').trim().lowercase()
                if (k == targetKey) {
                    return clean.substringAfter('=').trim()
                }
            }
        }
        return null
    }

    private fun inferCarFolderName(prefix: String, acdPath: String?, archiveName: String): String {
        val p = prefix.trimEnd('/').substringAfterLast('/')
        if (p.isNotEmpty() && p.lowercase() != "cars" && p.lowercase() != "content") return p
        val fromAcd = acdPath?.replace('\\', '/')?.split('/')
        if (fromAcd != null && fromAcd.size >= 2) {
            val parent = fromAcd[fromAcd.size - 2]
            if (parent.isNotEmpty() && parent.lowercase() != "cars" && parent.lowercase() != "content") return parent
        }
        return archiveName.substringBeforeLast('.')
    }

    private fun findRootPrefix(paths: Set<String>): String {
        val markers = setOf("car.ini", "data.acd", "surfaces.ini", "models.ini", "ui_car.json", "ui_track.json")
        for (p in paths) {
            val parts = p.split('/')
            if (parts.size >= 2 && (parts.last().lowercase() in markers || (parts.last().lowercase().startsWith("models_") && parts.last().lowercase().endsWith(".ini")))) {
                val idx = parts.indexOfFirst {
                    val l = it.lowercase()
                    l == "data" || l == "ui" || l == "data.acd" || l == "models.ini" || (l.startsWith("models_") && l.endsWith(".ini"))
                }
                if (idx > 0) return parts.take(idx).joinToString("/") + "/"
            }
        }
        return ""
    }

    private fun detectKind(lowerPaths: Set<String>): String {
        val carSignals = listOf("data/car.ini", "data.acd", "ui/ui_car.json", "data/driver3d.ini")
        val trackSignals = listOf("data/surfaces.ini", "models.ini", "ui/ui_track.json", "ai/fast_lane.ai")
        val carScore = lowerPaths.count { p -> carSignals.any { p.endsWith(it) } }
        val trackScore = lowerPaths.count { p -> trackSignals.any { p.endsWith(it) } || p.contains("models_") && p.endsWith(".ini") }
        return when {
            carScore > trackScore -> "car"
            trackScore > carScore -> "track"
            else -> "unknown"
        }
    }

    private fun isInterestingText(lower: String): Boolean =
        lower.endsWith(".ini") || lower.endsWith(".json")

    private fun readCapped(input: InputStream, cap: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > cap) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun skipCount(input: InputStream): Long {
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }

    private fun fail(fileName: String, msg: String, count: Int = 0, size: Long = 0L) = ValidationResult(
        fileName = fileName,
        modKind = "Desconhecido",
        status = ValidationStatus.ERROR,
        totalEntries = count,
        totalBytes = size,
        packedDataAcd = false,
        errors = listOf(msg),
        warnings = emptyList(),
        info = emptyList()
    )
}
