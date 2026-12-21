package com.kaique.acmodvalidator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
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
    private var pendingRaceIniContent: String? = null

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

    private val saveRaceIniLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val content = pendingRaceIniContent
        if (uri != null && content != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this, "race.ini salvo!", Toast.LENGTH_SHORT).show()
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

        binding.btnGenRaceIni.setOnClickListener {
            showRaceIniDialog()
        }

        binding.btnCopyReport.setOnClickListener {
            if (lastFullReport.isNotBlank()) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("AC Mod Validator", lastFullReport))
                Toast.makeText(this, "Copiado para a área de transferência!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setBusy(busy: Boolean, hint: String = "") {
        binding.btnPickZip.isEnabled = !busy
        binding.btnPickLog.isEnabled = !busy
        binding.btnGenRaceIni.isEnabled = !busy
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

    private fun showRaceIniDialog() {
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
            .setTitle("Gerar race.ini (Practice)")
            .setView(container)
            .setPositiveButton("Gerar e salvar") { _, _ ->
                val ini = RaceIniGenerator.build(
                    carModel = etCar.text.toString(),
                    skin = etSkin.text.toString(),
                    track = etTrack.text.toString(),
                    configTrack = etConfig.text.toString(),
                    spawnSet = etSpawn.text.toString()
                )
                pendingRaceIniContent = ini
                lastFullReport = ini
                binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_ok))
                binding.tvStatusBadge.text = "RACE.INI PRONTO"
                binding.tvMeta.text = "Carro: ${etCar.text} • Pista: ${etTrack.text} (${etConfig.text})"
                binding.tvReport.text = ini
                binding.btnCopyReport.isEnabled = true
                saveRaceIniLauncher.launch("race.ini")
            }
            .setNeutralButton("Só mostrar") { _, _ ->
                val ini = RaceIniGenerator.build(
                    carModel = etCar.text.toString(),
                    skin = etSkin.text.toString(),
                    track = etTrack.text.toString(),
                    configTrack = etConfig.text.toString(),
                    spawnSet = etSpawn.text.toString()
                )
                lastFullReport = ini
                binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_ok))
                binding.tvStatusBadge.text = "RACE.INI PRONTO"
                binding.tvMeta.text = "Carro: ${etCar.text} • Pista: ${etTrack.text} (${etConfig.text})"
                binding.tvReport.text = ini
                binding.btnCopyReport.isEnabled = true
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun renderResult(res: ValidationResult) {
        val (label, colorRes) = when (res.status) {
            ValidationStatus.OK -> "OK — SEM ERROS" to R.color.status_ok
            ValidationStatus.WARN -> "ATENÇÃO — ${res.warnings.size} AVISO(S)" to R.color.status_warn
            ValidationStatus.ERROR -> "ERRO — ${res.errors.size} PROBLEMA(S)" to R.color.status_error
        }

        binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, colorRes))
        binding.tvStatusBadge.text = label
        val mb = String.format("%.2f MB", res.totalBytes / (1024.0 * 1024.0))
        val metaText = "${res.fileName}\nTipo: ${res.modKind} • ${res.totalEntries} itens • $mb"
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
