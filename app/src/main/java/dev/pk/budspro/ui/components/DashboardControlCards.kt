package dev.pk.budspro.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pk.budspro.Buds
import dev.pk.budspro.FotaState
import dev.pk.budspro.R
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.NoiseMode
import dev.pk.budspro.ui.icons.BudsIcons

/** Primary Touchpad Lock card displaying live sync state between phone preference and earbuds. */
@Composable
fun TouchpadLockSection(
    lock: Boolean,
    state: BudsState,
    onLock: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    ExpressiveSectionCard(
        title = stringResource(R.string.section_touchpad),
        icon = if (lock) BudsIcons.Lock else BudsIcons.LockOpen,
        emphasized = lock,
        modifier = Modifier.testTag("touchpad_lock_card"),
    ) {
        ExpressiveSwitchRow(
            title = stringResource(R.string.lock_touch_title),
            subtitle = stringResource(R.string.lock_touch_subtitle),
            checked = lock,
            onCheckedChange = onLock,
            emphasized = lock,
            testTag = "lock_touch_switch",
        )

        if (state.touchLocked != null && state.touchLocked != lock) {
            ExpressiveHintBanner(
                text = stringResource(
                    if (state.touchLocked) R.string.lock_mismatch_locked else R.string.lock_mismatch_unlocked,
                ),
                icon = BudsIcons.WarningAmber,
                containerColor = if (lock) cs.surface.copy(alpha = 0.25f) else cs.surfaceContainerHighest,
                contentColor = if (lock) cs.onPrimaryContainer else cs.onSurfaceVariant,
            )
        }
    }
}

/** Quick Noise Control card covering ANC/Ambient/Off, level tuning, and Voice Detect timeout. */
@Composable
fun QuickNoiseControlSection(state: BudsState) {
    val cs = MaterialTheme.colorScheme
    ExpressiveSectionCard(
        title = stringResource(R.string.section_noise),
        icon = BudsIcons.NoiseAware,
        modifier = Modifier.testTag("noise_control_card"),
    ) {
        ExpressiveConnectedButtonGroup(
            options = listOf(
                Triple(NoiseMode.OFF, stringResource(R.string.noise_off), BudsIcons.NoiseControlOff),
                Triple(NoiseMode.ANC, stringResource(R.string.noise_anc), BudsIcons.NoiseAware),
                Triple(NoiseMode.AMBIENT, stringResource(R.string.noise_ambient), BudsIcons.Hearing),
            ),
            selected = state.noiseMode,
            onSelect = Buds::setNoiseMode,
            testTagPrefix = "noise_mode",
        )

        AnimatedVisibility(
            visible = state.noiseMode == NoiseMode.ANC,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.anc_level_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurfaceVariant,
                )
                ExpressiveConnectedButtonGroup(
                    options = listOf(
                        Triple(1, stringResource(R.string.anc_high), null),
                        Triple(0, stringResource(R.string.anc_low), null),
                    ),
                    selected = state.ancLevel,
                    onSelect = Buds::setAncLevel,
                    testTagPrefix = "anc_level",
                )
            }
        }

        AnimatedVisibility(
            visible = state.noiseMode == NoiseMode.AMBIENT,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            var sliderVal by remember(state.ambientVolume) { mutableFloatStateOf(state.ambientVolume.toFloat()) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.ambient_level_label, sliderVal.toInt() + 1),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurfaceVariant,
                )
                Slider(
                    value = sliderVal,
                    onValueChange = { sliderVal = it },
                    valueRange = 0f..3f,
                    steps = 2,
                    onValueChangeFinished = { Buds.setAmbientVolume(sliderVal.toInt()) },
                    modifier = Modifier.testTag("ambient_level_slider"),
                )
            }
        }

        HorizontalDivider(color = cs.outlineVariant)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.voice_detect_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurface,
                )
                Text(
                    text = stringResource(R.string.voice_detect_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            val selectedVoice: Int? = if (state.detectConversations) {
                state.detectConversationsDuration.coerceIn(0, 2)
            } else {
                null
            }
            ExpressiveConnectedButtonGroup(
                options = listOf(
                    Triple(null, stringResource(R.string.noise_off), null),
                    Triple(0, stringResource(R.string.timeout_5s), null),
                    Triple(1, stringResource(R.string.timeout_10s), null),
                    Triple(2, stringResource(R.string.timeout_15s), null),
                ),
                selected = selectedVoice,
                onSelect = Buds::setVoiceDetectSelection,
                testTagPrefix = "voice_detect",
            )
        }
    }
}

/**
 * Interactive footer card displaying decoded Samsung firmware version (e.g., R190XXU0AVF1)
 * and opening the Software Update bottom sheet.
 */
@Composable
fun SoftwareUpdateFooterCard(
    state: BudsState,
    fotaState: FotaState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val checkResult = (fotaState as? FotaState.Idle)?.checkResult
    val hasUpdate = checkResult?.isUpdateAvailable == true
    val primaryLine = state.swVersion?.let { stringResource(R.string.firmware_footer_version, it) }
        ?: stringResource(R.string.section_software_update)
    val secondaryLine = state.build?.let {
        stringResource(R.string.firmware_footer_build, it, state.extRevision ?: 0)
    } ?: stringResource(R.string.update_version_unknown)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (hasUpdate) cs.primaryContainer else cs.surfaceContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .heightIn(min = 64.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .testTag("software_update_footer_card"),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (hasUpdate) cs.primary else cs.secondaryContainer),
            ) {
                Icon(
                    imageVector = BudsIcons.SystemUpdate,
                    contentDescription = null,
                    tint = if (hasUpdate) cs.onPrimary else cs.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = primaryLine,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (hasUpdate) cs.onPrimaryContainer else cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasUpdate) {
                        ExpressivePillBadge(
                            text = stringResource(R.string.update_badge_available),
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary,
                            horizontalPadding = 8.dp,
                            verticalPadding = 2.dp,
                        )
                    }
                }
                Text(
                    text = secondaryLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasUpdate) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = BudsIcons.ChevronRight,
                contentDescription = stringResource(R.string.section_software_update),
                tint = if (hasUpdate) cs.onPrimaryContainer else cs.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
