package com.kaique.acmodvalidator

import android.net.Uri
import android.os.Bundle
import android.view.View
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

    private val pickZipLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) analyzeMod(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnPickZip.setOnClickListener {
            pickZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
        }
    }

    private fun analyzeMod(uri: Uri) {
        binding.btnPickZip.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE
        binding.tvStatusBadge.text = getString(R.string.scanning)
        binding.tvMeta.text = "Lendo arquivo sem carregar .kn5/.dds na memória…"
        binding.tvReport.text = ""
        binding.cardStatus.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_neutral))

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ModValidator.validateZip(this@MainActivity, uri)
            }
            renderResult(result)
            binding.progressBar.visibility = View.GONE
            binding.btnPickZip.isEnabled = true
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
        binding.tvMeta.text = "${res.fileName}\nTipo: ${res.modKind} • ${res.totalEntries} arquivos • $mb"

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
        binding.tvReport.text = sb.toString().trim()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
