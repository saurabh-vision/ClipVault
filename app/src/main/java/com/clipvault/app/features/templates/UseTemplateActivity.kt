package com.clipvault.app.features.templates

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.ui.theme.ClipVaultTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Lightweight, translucent dialog activity for filling template variables and copying
 * to clipboard when invoked from the keyboard or an external intent.
 */
@AndroidEntryPoint
class UseTemplateActivity : ComponentActivity() {

    @Inject
    lateinit var templateRepository: TemplateRepository

    @Inject
    lateinit var clipboardHelper: ClipboardHelper

    companion object {
        const val EXTRA_TEMPLATE_ID: String = "extra_template_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val templateId = intent.getLongExtra(EXTRA_TEMPLATE_ID, -1L)
        if (templateId <= 0L) {
            Toast.makeText(this, "Template not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            ClipVaultTheme {
                val template by templateRepository.getTemplate(templateId)
                    .collectAsStateWithLifecycle(initialValue = null)

                val current = template
                if (current != null) {
                    UseTemplateSheet(
                        template = current,
                        onDismiss = { finish() },
                        onCopy = { text ->
                            clipboardHelper.copy(text = text, isSensitive = false)
                            lifecycleScope.launch {
                                templateRepository.markUsed(current.id)
                                Toast.makeText(
                                    this@UseTemplateActivity,
                                    "Copied to clipboard",
                                    Toast.LENGTH_SHORT,
                                ).show()
                                finish()
                            }
                        },
                    )
                }
            }
        }
    }
}

