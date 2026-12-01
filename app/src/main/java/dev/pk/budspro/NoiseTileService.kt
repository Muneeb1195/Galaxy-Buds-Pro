package dev.pk.budspro

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.pk.budspro.protocol.NoiseMode

/** Quick Settings tile that cycles Galaxy Buds Pro noise control (Off -> ANC -> Ambient). */
class NoiseTileService : TileService() {
    override fun onStartListening() {
        Buds.init(this)
        render(currentMode())
    }

    override fun onClick() {
        Buds.init(this)
        val next = Buds.cycleNoiseMode()
        render(next)
    }

    private fun currentMode(): Int = Buds.state.value.noiseMode ?: Buds.prefs.lastNoiseMode.value

    private fun render(mode: Int) {
        val tile = qsTile ?: return
        tile.state = if (mode == NoiseMode.OFF) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.subtitle = when (mode) {
            NoiseMode.ANC -> getString(R.string.tile_noise_anc)
            NoiseMode.AMBIENT -> getString(R.string.tile_noise_ambient)
            else -> getString(R.string.tile_noise_off)
        }
        tile.updateTile()
    }
}
