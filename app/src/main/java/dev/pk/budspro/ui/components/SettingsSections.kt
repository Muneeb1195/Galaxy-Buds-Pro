@file:OptIn(ExperimentalLayoutApi::class)

package dev.pk.budspro.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.pk.budspro.Buds
import dev.pk.budspro.R
import dev.pk.budspro.protocol.BudsState
import dev.pk.budspro.protocol.TouchOption
import dev.pk.budspro.ui.icons.BudsIcons

/**
 * Collapsible Sound & Connectivity card housing Equalizer presets, Game mode,
 * and Seamless earbud connection.
 */
@Composable
fun SoundAndConnectivitySection(
    state: BudsState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val eqPresets = listOf(
        0 to stringResource(R.string.eq_normal),
        1 to stringResource(R.string.eq_bass),
        2 to stringResource(R.string.eq_soft),
        3 to stringResource(R.string.eq_dynamic),
        4 to stringResource(R.string.eq_clear),
        5 to stringResource(R.string.eq_treble),
    )
    val activeEq = eqPresets.firstOrNull { it.first == state.equalizer }?.second
        ?: stringResource(R.string.eq_normal)
    val summary = buildList {
        add(activeEq)
        if (state.gamingMode) add(stringResource(R.string.summary_game_on))
        if (state.seamlessConnection) add(stringResource(R.string.summary_seamless_on))
    }.joinToString(" · ")

    ExpressiveCollapsibleCard(
        title = stringResource(R.string.section_sound),
        summary = summary,
        icon = BudsIcons.Equalizer,
        expanded = expanded,
        onToggle = onToggleExpanded,
        headerTestTag = "sound_connectivity_header",
        badgeColor = cs.tertiaryContainer,
        iconTint = cs.onTertiaryContainer,
        modifier = modifier.testTag("sound_connectivity_card"),
    ) {
        Text(
            text = stringResource(R.string.equalizer_label),
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            eqPresets.forEach { (id, name) ->
                val selected = state.equalizer == id
                FilterChip(
                    selected = selected,
                    onClick = { Buds.setEqualizer(id) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = cs.secondaryContainer,
                        selectedLabelColor = cs.onSecondaryContainer,
                        selectedLeadingIconColor = cs.onSecondaryContainer,
                    ),
                    leadingIcon = if (selected) {
                        { Icon(BudsIcons.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else {
                        null
                    },
                    label = { Text(name) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("eq_preset_$id"),
                )
            }
        }

        HorizontalDivider(color = cs.outlineVariant)

        ExpressiveSwitchRow(
            title = stringResource(R.string.game_mode_title),
            subtitle = stringResource(R.string.game_mode_subtitle),
            checked = state.gamingMode,
            onCheckedChange = Buds::setGamingMode,
            leadingIcon = BudsIcons.SportsEsports,
            testTag = "game_mode_switch",
        )

        HorizontalDivider(color = cs.outlineVariant)

        ExpressiveSwitchRow(
            title = stringResource(R.string.seamless_title),
            subtitle = stringResource(R.string.seamless_subtitle),
            checked = state.seamlessConnection,
            onCheckedChange = Buds::setSeamlessConnection,
            leadingIcon = BudsIcons.Devices,
            testTag = "seamless_connection_switch",
        )
    }
}

/**
 * Collapsible Touch Gestures & Find card housing touch-and-hold mappings,
 * noise cycle customization, double-tap edge volume, and Find my earbuds chime.
 */
@Composable
fun TouchAndFindSection(
    state: BudsState,
    lock: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val ringing = state.findingEarbuds
    val touchOptions = listOf(
        TouchOption.NOISE_CONTROL to stringResource(R.string.touch_opt_noise),
        TouchOption.VOICE_ASSISTANT to stringResource(R.string.touch_opt_assistant),
        TouchOption.VOLUME to stringResource(R.string.touch_opt_volume),
        TouchOption.SPOTIFY to stringResource(R.string.touch_opt_spotify),
    )
    val leftLabel = touchOptions.firstOrNull { it.first == state.touchOptionL }?.second
        ?: stringResource(R.string.touch_opt_other, state.touchOptionL)
    val rightLabel = touchOptions.firstOrNull { it.first == state.touchOptionR }?.second
        ?: stringResource(R.string.touch_opt_other, state.touchOptionR)
    val holdText = if (state.touchOptionL == state.touchOptionR) leftLabel else "$leftLabel / $rightLabel"
    val summary = buildList {
        if (ringing) add(stringResource(R.string.find_stop))
        add(stringResource(R.string.summary_hold_prefix, holdText))
        if (state.outsideDoubleTap) add(stringResource(R.string.summary_edge_on))
    }.joinToString(" · ")

    val dividerColor = cs.outlineVariant

    ExpressiveCollapsibleCard(
        title = stringResource(R.string.section_touch_find),
        summary = summary,
        icon = if (ringing) BudsIcons.NotificationsActive else BudsIcons.TouchApp,
        expanded = expanded,
        onToggle = onToggleExpanded,
        headerTestTag = "touch_find_header",
        badgeColor = if (ringing) cs.errorContainer else cs.secondaryContainer,
        iconTint = if (ringing) cs.onErrorContainer else cs.onSecondaryContainer,
        summaryColor = if (ringing) cs.error else cs.onSurfaceVariant,
        modifier = modifier.testTag("touch_controls_card"),
    ) {
        AnimatedVisibility(visible = lock) {
            ExpressiveHintBanner(
                text = stringResource(R.string.touch_locked_note),
                icon = BudsIcons.Lock,
            )
        }

        Text(
            text = stringResource(R.string.touch_hold_label),
            style = MaterialTheme.typography.titleSmall,
            color = cs.onSurfaceVariant,
        )

        ExpressiveDropdownRow(
            label = stringResource(R.string.battery_left),
            selected = state.touchOptionL,
            options = touchOptions,
            onSelect = { Buds.setTouchOptions(it, state.touchOptionR) },
            testTag = "touch_hold_left",
            fallbackLabel = stringResource(R.string.touch_opt_other, state.touchOptionL),
        )

        ExpressiveDropdownRow(
            label = stringResource(R.string.battery_right),
            selected = state.touchOptionR,
            options = touchOptions,
            onSelect = { Buds.setTouchOptions(state.touchOptionL, it) },
            testTag = "touch_hold_right",
            fallbackLabel = stringResource(R.string.touch_opt_other, state.touchOptionR),
        )

        HorizontalDivider(color = dividerColor)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.noise_cycle_label),
                style = MaterialTheme.typography.titleSmall,
                color = cs.onSurface,
            )
            Text(
                text = stringResource(R.string.noise_cycle_hint),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
            val activeCount = listOf(state.noiseCycleAnc, state.noiseCycleAmbient, state.noiseCycleOff).count { it }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                NoiseCycleChip(
                    label = stringResource(R.string.noise_anc),
                    selected = state.noiseCycleAnc,
                    canUnselect = activeCount > 2,
                    testTag = "noise_cycle_anc",
                    onToggle = {
                        Buds.setNoiseControlCycle(
                            anc = !state.noiseCycleAnc,
                            ambient = state.noiseCycleAmbient,
                            off = state.noiseCycleOff,
                        )
                    },
                )
                NoiseCycleChip(
                    label = stringResource(R.string.noise_ambient),
                    selected = state.noiseCycleAmbient,
                    canUnselect = activeCount > 2,
                    testTag = "noise_cycle_ambient",
                    onToggle = {
                        Buds.setNoiseControlCycle(
                            anc = state.noiseCycleAnc,
                            ambient = !state.noiseCycleAmbient,
                            off = state.noiseCycleOff,
                        )
                    },
                )
                NoiseCycleChip(
                    label = stringResource(R.string.noise_off),
                    selected = state.noiseCycleOff,
                    canUnselect = activeCount > 2,
                    testTag = "noise_cycle_off",
                    onToggle = {
                        Buds.setNoiseControlCycle(
                            anc = state.noiseCycleAnc,
                            ambient = state.noiseCycleAmbient,
                            off = !state.noiseCycleOff,
                        )
                    },
                )
            }
        }

        HorizontalDivider(color = dividerColor)

        ExpressiveSwitchRow(
            title = stringResource(R.string.edge_double_tap_title),
            subtitle = stringResource(R.string.edge_double_tap_subtitle),
            checked = state.outsideDoubleTap,
            onCheckedChange = Buds::setOutsideDoubleTap,
            leadingIcon = BudsIcons.VolumeUp,
            testTag = "edge_double_tap_switch",
        )

        HorizontalDivider(color = dividerColor)

        Surface(
            shape = if (ringing) RoundedCornerShape(20.dp) else RectangleShape,
            color = if (ringing) cs.surfaceContainerHigh else Color.Transparent,
            border = if (ringing) BorderStroke(1.5.dp, cs.error.copy(alpha = 0.65f)) else null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(if (ringing) 14.dp else 0.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.section_find),
                        style = MaterialTheme.typography.titleSmall,
                        color = cs.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (ringing) {
                        Surface(
                            shape = CircleShape,
                            color = cs.error.copy(alpha = 0.16f),
                            modifier = Modifier.testTag("find_ringing_badge"),
                        ) {
                            Text(
                                text = stringResource(R.string.find_ringing_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.error,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.find_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Button(
                    onClick = { Buds.findEarbuds(!ringing) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (ringing) cs.error else cs.primary,
                        contentColor = if (ringing) cs.onError else cs.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("find_earbuds_button"),
                ) {
                    Icon(
                        imageVector = if (ringing) BudsIcons.Stop else BudsIcons.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(if (ringing) R.string.find_stop else R.string.find_start),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun NoiseCycleChip(
    label: String,
    selected: Boolean,
    canUnselect: Boolean,
    testTag: String,
    onToggle: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = { if (!selected || canUnselect) onToggle() },
        enabled = !selected || canUnselect,
        shape = CircleShape,
        leadingIcon = if (selected) {
            { Icon(BudsIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
        } else {
            null
        },
        label = { Text(label) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
    )
}
