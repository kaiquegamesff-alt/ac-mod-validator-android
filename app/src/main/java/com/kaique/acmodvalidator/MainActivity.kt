package com.kaique.acmodvalidator

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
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

    private val pickArchiveLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) analyzeMod(uri)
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

        binding.btnCopyReport.setOnClickListener {
            if (lastFullReport.isNotBlank()) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("AC Mod Validator", lastFullReport))
                Toast.makeText(this, "Relatório copiado!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun analyzeMod(uri: Uri) {
        binding.btnPickZip.isEnabled = false
        binding.btnCopyReport.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE
        binding.tvStatusBadge.text = getString(R.string.scanning)
        binding.tvMeta.text = "Lendo arquivo sem carregar .kn5/.dds na memória…"
        binding.tvReport.text = ""
        lastFullReport = ""
        binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_neutral))

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ModValidator.validateArchive(this@MainActivity, uri)
            }
            renderResult(result)
            binding.progressBar.visibility = View.GONE
            binding.btnPickZip.isEnabled = true
            binding.btnCopyReport.isEnabled = lastFullReport.isNotBlank()
        }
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
        val metaText = "${res.fileName}\nTipo: ${res.modKind} • ${res.totalEntries} arquivos • $mb"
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
