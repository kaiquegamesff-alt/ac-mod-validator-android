package com.kaique.acmodvalidator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.kaique.acmodvalidator.databinding.ActivityMainBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastFullReport: String = ""
    private var pendingSaveContent: String? = null
    private var contentIndex: ContentIndex? = null

    private val prefs by lazy { getSharedPreferences("ac_prefs", Context.MODE_PRIVATE) }

    private val pickArchiveLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) analyzeMod(uri)
    }

    private val pickLogLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) analyzeLog(uri)
    }

    private val pickContentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            prefs.edit().putString("content_tree_uri", uri.toString()).apply()
            scanContentFolder(uri)
        }
    }

    private val saveFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val content = pendingSaveContent
        if (uri != null && content != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this, "Arquivo salvo!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Erro ao salvar: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnPickZip.setOnClickListener {
            pickArchiveLauncher.launch(
                arrayOf(
                    "application/zip",
                    "application/x-zip-compressed",
                    "application/x-7z-compressed",
                    "application/x-rar-compressed",
                    "application/vnd.rar",
                    "*/*"
                )
            )
        }

        binding.btnPickLog.setOnClickListener {
            pickLogLauncher.launch(arrayOf("text/plain", "*/*"))
        }

        binding.btnPickContent.setOnClickListener {
            pickContentTreeLauncher.launch(null)
        }

        binding.btnGenRaceIni.setOnClickListener {
            val idx = contentIndex
            if (idx != null && (idx.cars.isNotEmpty() || idx.tracks.isNotEmpty())) {
                showRaceIniPickerDialog(idx)
            } else {
                showRaceIniManualDialog()
            }
        }

        binding.btnVideoPreset.setOnClickListener {
            showVideoPresetDialog()
        }

        binding.btnCopyReport.setOnClickListener {
            if (lastFullReport.isNotBlank()) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("AC Mod Validator", lastFullReport))
                Toast.makeText(this, "Copiado para a área de transferência!", Toast.LENGTH_SHORT).show()
            }
        }

        // Auto-load saved content/ folder on startup if still permitted
        prefs.getString("content_tree_uri", null)?.let { raw ->
            val savedUri = Uri.parse(raw)
            if (contentResolver.persistedUriPermissions.any { it.uri == savedUri && it.isReadPermission }) {
                scanContentFolder(savedUri)
            }
        }
    }

    private fun setBusy(busy: Boolean, hint: String = "") {
        binding.btnPickZip.isEnabled = !busy
        binding.btnPickLog.isEnabled = !busy
        binding.btnPickContent.isEnabled = !busy
        binding.btnGenRaceIni.isEnabled = !busy
        binding.btnVideoPreset.isEnabled = !busy
        binding.progressBar.visibility = if (busy) View.VISIBLE else View.GONE
        if (busy) {
            binding.btnCopyReport.isEnabled = false
            binding.tvStatusBadge.text = getString(R.string.scanning)
            binding.tvMeta.text = hint
            binding.tvReport.text = ""
            lastFullReport = ""
            binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_neutral))
        } else {
            binding.btnCopyReport.isEnabled = lastFullReport.isNotBlank()
        }
    }

    private fun analyzeMod(uri: Uri) {
        setBusy(true, "Lendo arquivo sem carregar .kn5/.dds na memória…")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ModValidator.validateArchive(this@MainActivity, uri)
            }
            renderResult(result)
            setBusy(false)
        }
    }

    private fun analyzeLog(uri: Uri) {
        setBusy(true, "Analisando log.txt em busca de crashes…")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                LogAnalyzer.analyze(this@MainActivity, uri)
            }
            renderResult(result)
            setBusy(false)
        }
    }

    private fun scanContentFolder(uri: Uri) {
        setBusy(true, "Lendo carros, skins, pistas e layouts da pasta content/…")
        scope.launch {
            val idx = withContext(Dispatchers.IO) {
                ContentScanner.scan(this@MainActivity, uri)
            }
            contentIndex = idx
            val warnings = mutableListOf<String>()
            val info = mutableListOf<String>()
            info.add("Carros encontrados: ${idx.cars.size}")
            idx.cars.forEach { car ->
                val dataTag = when {
                    car.hasDataFolder -> "data/"
                    car.hasDataAcd -> "data.acd"
                    else -> "SEM data"
                }
                info.add("• ${car.id} [$dataTag, ${car.skins.size} skins]")
                if (car.sfxBanks.isNotEmpty() && car.sfxBanks.none { it.equals(car.id, true) }) {
                    warnings.add("Carro '${car.id}': .bank diferente da pasta (${car.sfxBanks.joinToString()}).")
                }
            }
            info.add("")
            info.add("Pistas encontradas: ${idx.tracks.size}")
            idx.tracks.forEach { t ->
                val lay = if (t.layouts.isNotEmpty()) "layouts: ${t.layouts.joinToString(", ")}" else "layout único"
                info.add("• ${t.id} ($lay)")
            }

            val status = when {
                idx.cars.isEmpty() && idx.tracks.isEmpty() -> ValidationStatus.ERROR
                warnings.isNotEmpty() -> ValidationStatus.WARN
                else -> ValidationStatus.OK
            }
            val errors = if (idx.cars.isEmpty() && idx.tracks.isEmpty()) {
                listOf("Nenhuma pasta cars/ ou tracks/ encontrada. Selecione a pasta raiz do Assetto Corsa ou a pasta content/.")
            } else emptyList()

            renderResult(
                ValidationResult(
                    fileName = "content/",
                    modKind = "Biblioteca AC",
                    status = status,
                    totalEntries = idx.cars.size + idx.tracks.size,
                    totalBytes = 0L,
                    packedDataAcd = false,
                    errors = errors,
                    warnings = warnings,
                    info = info
                )
            )
            setBusy(false)
        }
    }

    private fun showRaceIniPickerDialog(idx: ContentIndex) {
        val pad = (18 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        fun label(txt: String) = TextView(this).apply {
            text = txt
            textSize = 12.5f
            container.addView(this)
        }
        fun spinner() = Spinner(this).apply { container.addView(this) }

        label("Carro")
        val spCar = spinner()
        val carNames = if (idx.cars.isNotEmpty()) idx.cars.map { it.id } else listOf("bmw_540_drift")
        spCar.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, carNames)

        label("Skin")
        val spSkin = spinner()

        label("Pista")
        val spTrack = spinner()
        val trackNames = if (idx.tracks.isNotEmpty()) idx.tracks.map { it.id } else listOf("suzuka1988")
        spTrack.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, trackNames)

        label("Layout (CONFIG_TRACK)")
        val spLayout = spinner()

        label("Spawn")
        val spSpawn = spinner()
        spSpawn.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("PIT", "START"))

        spCar.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val skins = idx.cars.getOrNull(pos)?.skins?.ifEmpty { listOf("BLACK") } ?: listOf("BLACK")
                spSkin.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, skins)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        spTrack.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val lays = idx.tracks.getOrNull(pos)?.layouts?.ifEmpty { listOf("") } ?: listOf("")
                val display = lays.map { it.ifEmpty { "(padrão)" } }
                spLayout.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, display)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        fun buildSelected(): String {
            val layRaw = spLayout.selectedItem?.toString().orEmpty()
            val lay = if (layRaw == "(padrão)") "" else layRaw
            return RaceIniGenerator.build(
                carModel = spCar.selectedItem?.toString().orEmpty(),
                skin = spSkin.selectedItem?.toString().orEmpty(),
                track = spTrack.selectedItem?.toString().orEmpty(),
                configTrack = lay,
                spawnSet = spSpawn.selectedItem?.toString() ?: "PIT"
            )
        }

        AlertDialog.Builder(this)
            .setTitle("Gerar race.ini (Practice)")
            .setView(container)
            .setPositiveButton("Gerar e salvar") { _, _ ->
                val ini = buildSelected()
                showGeneratedIni(ini, "RACE.INI PRONTO", "${spCar.selectedItem} • ${spTrack.selectedItem}")
                pendingSaveContent = ini
                saveFileLauncher.launch("race.ini")
            }
            .setNeutralButton("Só mostrar") { _, _ ->
                val ini = buildSelected()
                showGeneratedIni(ini, "RACE.INI PRONTO", "${spCar.selectedItem} • ${spTrack.selectedItem}")
            }
            .setNegativeButton("Manual") { _, _ -> showRaceIniManualDialog() }
            .show()
    }

    private fun showRaceIniManualDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (18 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }
        fun field(hint: String, default: String = "") = EditText(this).apply {
            this.hint = hint
            setText(default)
            isSingleLine = true
            container.addView(this)
        }

        val etCar = field("Carro (ex: bmw_540_drift)", "bmw_540_drift")
        val etSkin = field("Skin (ex: BLACK)", "BLACK")
        val etTrack = field("Pista (ex: suzuka1988)", "suzuka1988")
        val etConfig = field("Layout (ex: gp ou vazio)", "gp")
        val etSpawn = field("Spawn (PIT ou START)", "PIT")

        AlertDialog.Builder(this)
            .setTitle("Gerar race.ini (Manual)")
            .setView(container)
            .setPositiveButton("Gerar e salvar") { _, _ ->
                val ini = RaceIniGenerator.build(
                    etCar.text.toString(),
                    etSkin.text.toString(),
                    etTrack.text.toString(),
                    etConfig.text.toString(),
                    etSpawn.text.toString()
                )
                showGeneratedIni(ini, "RACE.INI PRONTO", "${etCar.text} • ${etTrack.text} (${etConfig.text})")
                pendingSaveContent = ini
                saveFileLauncher.launch("race.ini")
            }
            .setNeutralButton("Só mostrar") { _, _ ->
                val ini = RaceIniGenerator.build(
                    etCar.text.toString(),
                    etSkin.text.toString(),
                    etTrack.text.toString(),
                    etConfig.text.toString(),
                    etSpawn.text.toString()
                )
                showGeneratedIni(ini, "RACE.INI PRONTO", "${etCar.text} • ${etTrack.text} (${etConfig.text})")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showVideoPresetDialog() {
        val options = arrayOf(
            "SD845 Leve — 854×480 (máximo FPS)",
            "SD845 Equilibrado — 960×540",
            "SD845 Alto — 1280×720 (mais pesado)"
        )
        AlertDialog.Builder(this)
            .setTitle("Preset de video.ini")
            .setItems(options) { _, which ->
                val ini = when (which) {
                    0 -> VideoIniPresets.build(854, 480, shadows = 512, worldDetail = 1)
                    1 -> VideoIniPresets.build(960, 540, shadows = 512, worldDetail = 1)
                    else -> VideoIniPresets.build(1280, 720, shadows = 1024, worldDetail = 2)
                }
                showGeneratedIni(ini, "VIDEO.INI PRONTO", options[which])
                pendingSaveContent = ini
                saveFileLauncher.launch("video.ini")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showGeneratedIni(ini: String, badge: String, meta: String) {
        lastFullReport = ini
        binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_ok))
        binding.tvStatusBadge.text = badge
        binding.tvMeta.text = meta
        binding.tvReport.text = ini
        binding.btnCopyReport.isEnabled = true
    }

    private fun renderResult(res: ValidationResult) {
        val (label, colorRes) = when (res.status) {
            ValidationStatus.OK -> "OK — SEM ERROS" to R.color.status_ok
            ValidationStatus.WARN -> "ATENÇÃO — ${res.warnings.size} AVISO(S)" to R.color.status_warn
            ValidationStatus.ERROR -> "ERRO — ${res.errors.size} PROBLEMA(S)" to R.color.status_error
        }

        binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, colorRes))
        binding.tvStatusBadge.text = label
        val sizeText = if (res.totalBytes > 0L) {
            " • " + String.format("%.2f MB", res.totalBytes / (1024.0 * 1024.0))
        } else ""
        val metaText = "${res.fileName}\nTipo: ${res.modKind} • ${res.totalEntries} itens$sizeText"
        binding.tvMeta.text = metaText

        val sb = StringBuilder()
        if (res.errors.isNotEmpty()) {
            sb.appendLine("== ERROS ==")
            res.errors.forEach { sb.appendLine("[X] $it") }
            sb.appendLine()
        }
        if (res.warnings.isNotEmpty()) {
            sb.appendLine("== AVISOS ==")
            res.warnings.forEach { sb.appendLine("[!] $it") }
            sb.appendLine()
        }
        if (res.info.isNotEmpty()) {
            sb.appendLine("== DETALHES ==")
            res.info.forEach { sb.appendLine("[i] $it") }
        }
        val body = sb.toString().trim()
        binding.tvReport.text = body
        lastFullReport = buildString {
            appendLine("[AC Mod Validator] $label")
            appendLine(metaText)
            if (body.isNotEmpty()) {
                appendLine()
                appendLine(body)
            }
        }.trim()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
