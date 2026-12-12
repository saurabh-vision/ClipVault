package com.clipvault.app.features.keyboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saurabhvision.clipvault.R

private data class EmojiCategory(
    val titleRes: Int,
    val emojis: List<String>,
)

private val BUNDLED_EMOJI_CATEGORIES = listOf(
    EmojiCategory(
        R.string.emoji_cat_smileys,
        listOf("😀", "😂", "🥹", "😊", "😍", "🥰", "😎", "🤩", "🤔", "😅", "😭", "🙏", "🔥", "✨", "🎉", "🥳"),
    ),
    EmojiCategory(
        R.string.emoji_cat_gestures,
        listOf("👍", "👎", "👏", "🙌", "🤝", "✌️", "🤞", "🫶", "💪", "👌", "🫡", "👋", "☝️", "✍️", "👀", "💯"),
    ),
    EmojiCategory(
        R.string.emoji_cat_hearts,
        listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🤍", "💔", "❤️‍🔥", "💕", "💖", "💘", "⭐", "🌟", "💫", "⚡"),
    ),
    EmojiCategory(
        R.string.emoji_cat_objects,
        listOf("📱", "💻", "🔒", "🔑", "📋", "📝", "📌", "📅", "⏰", "📷", "🚀", "☕", "🍕", "🎵", "✅", "❌"),
    ),
)

/**
 * 100% offline bundled emoji picker panel with recent emojis and common categories.
 */
@Composable
fun KeyboardEmojiPanel(
    recentEmojis: List<String>,
    onEmojiSelected: (String) -> Unit,
    onBackspace: () -> Unit,
    onBackToLetters: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories = remember(recentEmojis) {
        if (recentEmojis.isNotEmpty()) {
            listOf(EmojiCategory(R.string.emoji_cat_recent, recentEmojis)) + BUNDLED_EMOJI_CATEGORIES
        } else {
            BUNDLED_EMOJI_CATEGORIES
        }
    }
    var selectedCategoryIdx by remember { mutableIntStateOf(0) }
    val safeIndex = selectedCategoryIdx.coerceIn(0, categories.lastIndex)

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBackToLetters) {
                Text(stringResource(R.string.emoji_back_abc))
            }
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(categories) { index, category ->
                    FilterChip(
                        selected = index == safeIndex,
                        onClick = { selectedCategoryIdx = index },
                        label = { Text(stringResource(category.titleRes)) },
                    )
                }
            }
            IconButton(
                onClick = onBackspace,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = stringResource(R.string.cd_backspace),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 48.dp),
                contentPadding = PaddingValues(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(categories[safeIndex].emojis) { emoji ->
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onEmojiSelected(emoji) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = emoji,
                            fontSize = 24.sp,
                        )
                    }
                }
            }
        }
    }
}
