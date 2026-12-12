package com.clipvault.app.features.quickaccess

import android.content.Context
import android.content.Intent
import com.clipvault.app.core.util.launchSafely
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.clipvault.app.MainActivity
import com.saurabhvision.clipvault.R
import com.clipvault.app.core.util.ClipboardHelper
import com.clipvault.app.data.local.DatabaseProvider
import com.clipvault.app.data.local.DatabaseState
import com.clipvault.app.data.local.ScanPreferences
import com.clipvault.app.data.local.entity.Clip
import com.clipvault.app.features.clips.ClipRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Hilt EntryPoint for Glance widgets to access ClipVault dependencies safely without field injection.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface QuickAccessEntryPoint {
    fun clipRepository(): ClipRepository
    fun clipboardHelper(): ClipboardHelper
    fun scanPreferences(): ScanPreferences
    fun databaseProvider(): DatabaseProvider
}

/**
 * Home-screen widget displaying pinned and favorite clips with one-tap copy.
 */
class PinnedClipsWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(180.dp, 110.dp),
            DpSize(260.dp, 180.dp),
            DpSize(340.dp, 250.dp),
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            QuickAccessEntryPoint::class.java,
        )

        val dbState = entryPoint.databaseProvider().state.value
        val isDbReady = dbState is DatabaseState.Ready

        val settings = entryPoint.scanPreferences().scanSettingsFlow.first()
        val clips = if (isDbReady) {
            val allActive = entryPoint.clipRepository().observeActive().first()
            WidgetData.filterAndRankClips(
                clips = allActive,
                limit = settings.widgetClipCount,
                includeFavorites = settings.widgetIncludeFavorites,
            )
        } else {
            emptyList()
        }

        provideContent {
            GlanceTheme {
                WidgetContainer(
                    isDbReady = isDbReady,
                    clips = clips,
                    showText = settings.widgetShowText,
                )
            }
        }
    }
}

@Composable
private fun WidgetContainer(
    isDbReady: Boolean,
    clips: List<Clip>,
    showText: Boolean,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .padding(12.dp),
    ) {
        // Widget Header
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Pinned Clips",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                ),
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(Intent(MainActivity.ACTION_SCAN))),
            )
            val pkg = androidx.glance.LocalContext.current.packageName
            Text(
                text = "Open",
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                ),
                modifier = GlanceModifier.clickable(
                    actionStartActivity(Intent().setClassName(pkg, "com.clipvault.app.MainActivity")),
                ),
            )
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        when {
            !isDbReady -> {
                Box(
                    modifier = GlanceModifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Open ClipVault to unlock",
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                    )
                }
            }
            clips.isEmpty() -> {
                Box(
                    modifier = GlanceModifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Pin clips in ClipVault to see them here",
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                    )
                }
            }
            else -> {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(clips, itemId = { it.id }) { clip ->
                        ClipItemRow(
                            clip = clip,
                            showText = showText,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipItemRow(
    clip: Clip,
    showText: Boolean,
) {
    val preview = WidgetData.formatWidgetPreview(clip, showText)
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .clickable(
                actionRunCallback<CopyClipActionCallback>(
                    actionParametersOf(CopyClipActionCallback.CLIP_ID_PARAM to clip.id),
                ),
            )
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = preview,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
            ),
            maxLines = 2,
            modifier = GlanceModifier.fillMaxWidth(),
        )
    }
}

/**
 * Action callback executed when a clip row in the widget is tapped to copy.
 */
class CopyClipActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val clipId = parameters[CLIP_ID_PARAM] ?: return
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            QuickAccessEntryPoint::class.java,
        )

        val clip = entryPoint.clipRepository().getById(clipId) ?: return

        try {
            entryPoint.clipboardHelper().copy(clip.content, isSensitive = false)
            withContext(Dispatchers.Main) {
                Toast.makeText(context, R.string.quick_panel_copied, Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            // If background clipboard access is blocked by OEM policies, fall back to opening QuickPanelActivity
            val fallbackIntent = Intent(context, QuickPanelActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.launchSafely(fallbackIntent)
        }
    }

    companion object {
        val CLIP_ID_PARAM = ActionParameters.Key<Long>("clip_id")
    }
}

