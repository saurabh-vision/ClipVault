package com.clipvault.app.features.templates

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.data.local.TemplatePreferences
import com.clipvault.app.data.local.entity.ClipSource
import com.clipvault.app.features.clips.ClipRepository
import com.clipvault.app.ui.theme.ClipVaultTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.map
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

    @Inject
    lateinit var clipRepository: ClipRepository

    @Inject
    lateinit var templatePreferences: TemplatePreferences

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
                val latestClipText by remember {
                    clipRepository.observeActive()
                        .map { clips -> clips.firstOrNull { !it.isSensitive }?.content }
                }.collectAsStateWithLifecycle(initialValue = null)
                var savedValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
                LaunchedEffect(templateId) {
                    savedValues = templatePreferences.getSavedValues(templateId)
                }

                val current = template
                if (current != null) {
                    UseTemplateSheet(
                        template = current,
                        savedValues = savedValues,
                        latestClipText = latestClipText,
                        onSaveValues = { values ->
                            lifecycleScope.launch {
                                templatePreferences.saveValues(current.id, values)
                            }
                        },
                        onDismiss = { finish() },
                        onSaveAsClip = { text ->
                            lifecycleScope.launch {
                                clipRepository.saveClip(text, ClipSource.MANUAL)
                                templateRepository.markUsed(current.id)
                                finish()
                            }
                        },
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

