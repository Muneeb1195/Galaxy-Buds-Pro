package dev.pk.budspro

import dev.pk.budspro.protocol.FirmwareBinary
import dev.pk.budspro.protocol.FirmwareVersionRelation
import dev.pk.budspro.protocol.FotaError
import dev.pk.budspro.protocol.FotaStage
import dev.pk.budspro.protocol.NearbyBudsPro

enum class Link { NO_PERMISSION, BT_OFF, NO_DEVICE, CONNECTING, CONNECTED, DISCONNECTED }

sealed interface FotaState {
    data class Idle(
        val checkResult: UpdateCheckResult? = null,
        val error: FotaError? = null,
    ) : FotaState

    data object Checking : FotaState

    data class Downloading(
        val progress: Float,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : FotaState

    data class ReadyToFlash(
        val binary: FirmwareBinary,
        val sourceLabel: String,
        val versionRelation: FirmwareVersionRelation = FirmwareVersionRelation.UNKNOWN,
        val installedVersion: String? = null,
    ) : FotaState

    data class Transferring(
        val stage: FotaStage,
        val progress: Float,
        val currentSegment: Int,
        val totalSegments: Int,
        val bytesPerSec: Int,
        val canCancel: Boolean,
    ) : FotaState

    data class Succeeded(
        val previousVersion: String?,
    ) : FotaState

    data class Failed(
        val error: FotaError,
    ) : FotaState
}

sealed interface FastPairState {
    data object Idle : FastPairState
    data object Scanning : FastPairState
    data class Discovered(val device: NearbyBudsPro) : FastPairState
    data class Bonding(val device: NearbyBudsPro) : FastPairState
    data class Paired(val address: String) : FastPairState
    data class Error(val message: String) : FastPairState
}
