@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.pk.budspro.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pk.budspro.R
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.Placement
import kotlinx.coroutines.delay

/**
 * Hero Material 3 Expressive battery & wear-status deck showing bespoke vector artwork
 * for Left Earbud, Right Earbud, and Charging Case directly above their respective battery percentages.
 */
@Composable
fun BatteryHeroDeck(
    state: BudsState,
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val heroGradient = Brush.verticalGradient(
        colors = listOf(
            cs.surfaceContainerHigh,
            cs.surfaceContainer,
        ),
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("battery_hero_deck"),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerHigh),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroGradient)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.section_battery),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                )
                if (connected) {
                    val wearingCount = listOf(state.placementL, state.placementR).count { it == Placement.WEARING }
                    val badgeLabel = when (wearingCount) {
                        2 -> stringResource(R.string.placement_wearing)
                        1 -> stringResource(R.string.placement_one_wearing)
                        else -> stringResource(R.string.placement_unknown)
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (wearingCount > 0) cs.secondaryContainer else cs.surfaceContainerHighest,
                    ) {
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (wearingCount > 0) cs.onSecondaryContainer else cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DeviceBatteryPod(
                    title = stringResource(R.string.battery_left),
                    iconRes = R.drawable.ic_bud_left,
                    contentDesc = stringResource(R.string.cd_bud_left),
                    level = if (connected) state.batteryL else null,
                    placementLabel = if (connected) placementLabel(state.placementL) else stringResource(R.string.placement_disconnected),
                    active = connected && state.placementL == Placement.WEARING,
                    present = connected && state.batteryL != null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("battery_pod_left"),
                )
                DeviceBatteryPod(
                    title = stringResource(R.string.battery_right),
                    iconRes = R.drawable.ic_bud_right,
                    contentDesc = stringResource(R.string.cd_bud_right),
                    level = if (connected) state.batteryR else null,
                    placementLabel = if (connected) placementLabel(state.placementR) else stringResource(R.string.placement_disconnected),
                    active = connected && state.placementR == Placement.WEARING,
                    present = connected && state.batteryR != null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("battery_pod_right"),
                )
                DeviceBatteryPod(
                    title = stringResource(R.string.battery_case),
                    iconRes = R.drawable.ic_buds_case,
                    contentDesc = stringResource(R.string.cd_buds_case),
                    level = if (connected) state.batteryCase else null,
                    placementLabel = when {
                        !connected -> stringResource(R.string.placement_disconnected)
                        state.batteryCase != null -> stringResource(R.string.status_connected)
                        else -> stringResource(R.string.placement_unknown)
                    },
                    active = connected && state.batteryCase != null,
                    present = connected && state.batteryCase != null,
                    useTertiaryAccent = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("battery_pod_case"),
                )
            }
        }
    }
}

private const val BATTERY_WAVE_SETTLE_MS = 5_000L

@Composable
private fun DeviceBatteryPod(
    title: String,
    @DrawableRes iconRes: Int,
    contentDesc: String,
    level: Int?,
    placementLabel: String,
    active: Boolean,
    present: Boolean,
    useTertiaryAccent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val lowBattery = level != null && level <= 20
    val targetProgress = (level?.coerceIn(0, 100) ?: 0) / 100f
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "battery_progress_$title",
    )

    // Let the wavy ring play briefly on entry or battery updates, then pause cleanly to save GPU/battery.
    var waveAnimating by remember { mutableStateOf(false) }
    LaunchedEffect(active, level) {
        if (active && level != null) {
            waveAnimating = true
            delay(BATTERY_WAVE_SETTLE_MS)
            waveAnimating = false
        } else {
            waveAnimating = false
        }
    }
    val waveAmplitude by animateFloatAsState(
        targetValue = if (waveAnimating) 0.55f else 0f,
        animationSpec = tween(durationMillis = 800),
        label = "battery_wave_amp_$title",
    )

    val containerColor by animateColorAsState(
        targetValue = when {
            lowBattery -> cs.errorContainer.copy(alpha = 0.55f)
            active && useTertiaryAccent -> cs.tertiary.copy(alpha = 0.14f)
            active -> cs.primaryContainer.copy(alpha = 0.65f)
            present -> cs.surfaceContainerLowest
            else -> cs.surfaceContainerLow
        },
        label = "pod_container_$title",
    )

    val accentColor by animateColorAsState(
        targetValue = when {
            lowBattery -> cs.error
            active && useTertiaryAccent -> cs.tertiary
            active -> cs.primary
            present -> cs.secondary
            else -> cs.outline
        },
        label = "pod_accent_$title",
    )

    val iconTint by animateColorAsState(
        targetValue = when {
            lowBattery -> cs.error
            active && useTertiaryAccent -> cs.tertiary
            active -> cs.onPrimaryContainer
            present -> cs.onSurface
            else -> cs.onSurfaceVariant.copy(alpha = 0.5f)
        },
        label = "pod_icon_$title",
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(76.dp),
            ) {
                CircularWavyProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.size(74.dp),
                    color = accentColor,
                    trackColor = cs.surfaceContainerHighest,
                    amplitude = { waveAmplitude },
                    waveSpeed = if (waveAmplitude > 0.01f) 15.dp else 0.dp,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) cs.surface.copy(alpha = 0.45f)
                            else cs.surfaceContainer.copy(alpha = 0.7f),
                        ),
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = contentDesc,
                        tint = iconTint,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = level?.let { "$it%" } ?: stringResource(R.string.battery_na),
                style = MaterialTheme.typography.headlineMedium,
                color = if (lowBattery) cs.error else cs.onSurface,
                maxLines = 1,
            )

            Spacer(Modifier.height(2.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurfaceVariant,
                maxLines = 1,
            )

            Spacer(Modifier.height(6.dp))

            Surface(
                shape = CircleShape,
                color = when {
                    lowBattery -> cs.error.copy(alpha = 0.14f)
                    active && useTertiaryAccent -> cs.tertiary.copy(alpha = 0.16f)
                    active -> cs.primary.copy(alpha = 0.14f)
                    else -> cs.surfaceContainerHighest.copy(alpha = 0.75f)
                },
            ) {
                Text(
                    text = placementLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        lowBattery -> cs.error
                        active && useTertiaryAccent -> cs.tertiary
                        active -> cs.primary
                        else -> cs.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun placementLabel(placement: Placement): String = when (placement) {
    Placement.WEARING -> stringResource(R.string.placement_wearing)
    Placement.IDLE -> stringResource(R.string.placement_idle)
    Placement.IN_CASE -> stringResource(R.string.placement_in_case)
    Placement.DISCONNECTED -> stringResource(R.string.placement_disconnected)
    Placement.UNKNOWN -> stringResource(R.string.placement_unknown)
}
