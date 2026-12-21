package com.kaique.acmodvalidator

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

object LogAnalyzer {
    private const val MAX_LOG_BYTES = 2 * 1024 * 1024

    fun analyze(context: Context, uri: Uri): ValidationResult {
        val displayName = queryDisplayName(context, uri) ?: "log.txt"
        val text = try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return fail(displayName, "Não foi possível abrir o log.")
            stream.use { input ->
                val raw = input.readBytes()
                if (raw.size > MAX_LOG_BYTES) {
                    String(raw, raw.size - MAX_LOG_BYTES, MAX_LOG_BYTES, Charsets.UTF_8)
                } else {
                    String(raw, Charsets.UTF_8)
                }
            }
        } catch (e: Exception) {
            return fail(displayName, "Erro ao ler log.txt: ${e.message ?: e.javaClass.simpleName}")
        }

        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val info = mutableListOf<String>()

        val carModel = Regex("""^MODEL=([^\r\n]+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)?.trim()
        val track = Regex("""^TRACK=([^\r\n]+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)?.trim()
        val config = Regex("""^CONFIG_TRACK=([^\r\n]*)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)?.trim()
        val adapter = Regex("""DESCRIPTION:\s*([^\r\n]+)""").find(text)?.groupValues?.get(1)?.trim()
        val width = Regex("""^WIDTH=(\d+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)
        val height = Regex("""^HEIGHT=(\d+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)
        val trackLen = Regex("""TRACK LENGTH:\s*([0-9.]+)""").find(text)?.groupValues?.get(1)

        if (!carModel.isNullOrBlank()) info.add("Carro: $carModel")
        if (!track.isNullOrBlank()) {
            val cfgSuffix = if (!config.isNullOrBlank()) " (layout: $config)" else ""
            info.add("Pista: $track$cfgSuffix")
        }
        if (!trackLen.isNullOrBlank()) info.add("Comprimento da pista: ${trackLen.toFloatOrNull()?.toInt() ?: trackLen} m")
        if (!adapter.isNullOrBlank()) info.add("GPU/Driver: $adapter")
        if (!width.isNullOrBlank() && !height.isNullOrBlank()) info.add("Resolução: ${width}x${height}")

        if (text.contains("CarAvatar::resetMultVolume") || text.contains("setAudioDistanceScale")) {
            errors.add("Crash de Áudio FMOD (resetMultVolume): o jogo não carregou o arquivo sfx/<nome>.bank. Renomeie a pasta do carro em content/cars/ para o mesmo nome do arquivo .bank dentro de sfx/.")
        }
        if (text.contains("content/driver/.kn5") || (text.contains("DriverModel::DriverModel") && text.contains("KEY_NOT_FOUND"))) {
            errors.add("Crash em DriverModel / data.acd: o AC não leu os .ini do carro (geralmente nome da pasta diferente da chave do data.acd, ou driver3d.ini sem [MODEL] NAME).")
        }
        if (text.contains("Flash textures are missing") || text.contains("FlameStart")) {
            errors.add("Crash de chamas (flames.ini): renomeie data/flames.ini e data/flame_presets.ini para .bak.")
        }
        if (text.contains("PITSTOP STRATEGY is NOT FOUND")) {
            errors.add("Crash de Pitstop Strategy: no race.ini, mude [SESSION_0] TYPE=1 (Practice) e SPAWN_SET=PIT.")
        }
        if (text.contains("SURFACE NOT FOUND")) {
            errors.add("Crash de pista (SURFACE NOT FOUND): falta data/surfaces.ini na pista ou no layout.")
        }
        if (text.contains("ksPerPixelMultiMap_emissive")) {
            errors.add("Shader ausente (ksPerPixelMultiMap_emissive): instale o shader em system/shaders/win/.")
        }
        if (text.contains("VERSION=extended", ignoreCase = true)) {
            errors.add("Mod requer CSP (VERSION=extended): mude para VERSION=2 no car.ini.")
        }
        if (text.contains("DInput input lost:")) {
            warnings.add("Aviso: 'DInput input lost:' detectado (normal em foco alternado no GameHub; se não virar, confira controls.ini).")
        }
        if (text.contains("Skin ") && text.contains("not available")) {
            warnings.add("A skin definida no race.ini não existe; o AC escolheu uma aleatória.")
        }

        val crashIdx = text.indexOf("CRASH in:")
        if (crashIdx >= 0) {
            val snippet = text.substring(crashIdx).lines().take(6).joinToString("\n").trim()
            if (errors.isEmpty()) {
                errors.add("Crash detectado sem regra conhecida:\n$snippet")
            } else {
                info.add("Trecho do crash:\n$snippet")
            }
        }

        val status = when {
            errors.isNotEmpty() -> ValidationStatus.ERROR
            warnings.isNotEmpty() -> ValidationStatus.WARN
            else -> ValidationStatus.OK
        }
        if (errors.isEmpty() && warnings.isEmpty()) {
            info.add("Nenhum crash ou erro crítico encontrado neste log.")
        }

        return ValidationResult(
            fileName = displayName,
            modKind = "Log AC",
            status = status,
            totalEntries = text.lines().size,
            totalBytes = text.toByteArray().size.toLong(),
            packedDataAcd = false,
            errors = errors,
            warnings = warnings,
            info = info
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return null
    }

    private fun fail(fileName: String, msg: String) = ValidationResult(
        fileName = fileName,
        modKind = "Log AC",
        status = ValidationStatus.ERROR,
        totalEntries = 0,
        totalBytes = 0L,
        packedDataAcd = false,
        errors = listOf(msg),
        warnings = emptyList(),
        info = emptyList()
    )
}
