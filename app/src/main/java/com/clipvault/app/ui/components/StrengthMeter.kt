package com.clipvault.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.saurabhvision.clipvault.R
import com.clipvault.app.security.PassphraseStrength
import kotlin.math.roundToInt

/**
 * Accessible, animated segmented strength bar displaying categorical strength and optional entropy bits.
 */
@Composable
fun StrengthMeter(
    strength: PassphraseStrength,
    entropyBits: Double? = null,
    modifier: Modifier = Modifier,
) {
    val activeSegments = when (strength) {
        PassphraseStrength.VERY_WEAK -> 1
        PassphraseStrength.WEAK -> 2
        PassphraseStrength.FAIR -> 3
        PassphraseStrength.GOOD -> 4
        PassphraseStrength.STRONG -> 5
    }

    val labelRes = when (strength) {
        PassphraseStrength.VERY_WEAK -> R.string.vault_setup_strength_very_weak
        PassphraseStrength.WEAK -> R.string.vault_setup_strength_weak
        PassphraseStrength.FAIR -> R.string.vault_setup_strength_fair
        PassphraseStrength.GOOD -> R.string.vault_setup_strength_good
        PassphraseStrength.STRONG -> R.string.vault_setup_strength_strong
    }
    val strengthText = stringResource(labelRes)

    val targetColor = when (strength) {
        PassphraseStrength.VERY_WEAK -> MaterialTheme.colorScheme.error
        PassphraseStrength.WEAK -> MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
        PassphraseStrength.FAIR -> MaterialTheme.colorScheme.tertiary
        PassphraseStrength.GOOD -> MaterialTheme.colorScheme.secondary
        PassphraseStrength.STRONG -> MaterialTheme.colorScheme.primary
    }
    val animatedColor by animateColorAsState(targetValue = targetColor, label = "StrengthColor")

    val bitsString = entropyBits?.let {
        stringResource(R.string.generator_entropy_bits, it.roundToInt())
    }

    val fullDescription = if (bitsString != null) {
        stringResource(R.string.vault_setup_strength_label, "$strengthText, $bitsString")
    } else {
        stringResource(R.string.vault_setup_strength_label, strengthText)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = fullDescription
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val inactiveColor = MaterialTheme.colorScheme.surfaceVariant
            for (i in 1..5) {
                val isFilled = i <= activeSegments
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isFilled) animatedColor else inactiveColor),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.vault_setup_strength_label, strengthText),
                style = MaterialTheme.typography.bodySmall,
                color = animatedColor,
            )

            if (bitsString != null) {
                Text(
                    text = bitsString,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

