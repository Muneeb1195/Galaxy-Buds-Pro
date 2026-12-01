package dev.pk.budspro.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Lightweight, zero-bloat Material Symbols Rounded 24dp vector icons used across the app,
 * replacing the ~25 MB material-icons-extended artifact.
 */
object BudsIcons {
    val Bluetooth: ImageVector by lazy {
        icon(
            "Bluetooth",
            "M17.71,7.71L12,2h-1v7.59L6.41,5L5,6.41L10.59,12L5,17.59L6.41,19L11,14.41V22h1l5.71,-5.71L13.41,12L17.71,7.71z" +
                "M13,5.83l1.88,1.88L13,9.59V5.83zM14.88,16.29L13,18.17v-3.76L14.88,16.29z",
        )
    }

    val BluetoothConnected: ImageVector by lazy {
        icon(
            "BluetoothConnected",
            "M7,12l-2,-2l-2,2l2,2L7,12zM17.71,7.71L12,2h-1v7.59L6.41,5L5,6.41L10.59,12L5,17.59L6.41,19L11,14.41V22h1l5.71,-5.71L13.41,12L17.71,7.71z" +
                "M13,5.83l1.88,1.88L13,9.59V5.83zM14.88,16.29L13,18.17v-3.76L14.88,16.29zM19,10l-2,2l2,2l2,-2L19,10z",
        )
    }

    val BluetoothDisabled: ImageVector by lazy {
        icon(
            "BluetoothDisabled",
            "M13,5.83l1.88,1.88l-1.6,1.6l1.41,1.41l3.02,-3.02L12,2h-1v5.03l2,2V5.83z" +
                "M5.41,4L4,5.41L10.59,12L5,17.59L6.41,19L11,14.41V22h1l4.29,-4.29l2.3,2.29L20,18.59L5.41,4z" +
                "M13,18.17v-3.76l1.88,1.88L13,18.17z",
        )
    }

    val BluetoothSearching: ImageVector by lazy {
        icon(
            "BluetoothSearching",
            "M14.24,12.01l2.32,2.32c0.28,-0.72 0.44,-1.51 0.44,-2.33c0,-0.82 -0.16,-1.59 -0.43,-2.31l-2.33,2.32z" +
                "M19.53,6.71l-1.26,1.26c0.63,1.21 0.98,2.57 0.98,4.02s-0.36,2.82 -0.98,4.02l1.2,1.2c0.97,-1.54 1.54,-3.36 1.54,-5.31" +
                "c-0.01,-1.89 -0.55,-3.67 -1.48,-5.19zM15.71,7.71L10,2H9v7.59L4.41,5L3,6.41L8.59,12L3,17.59L4.41,19L9,14.41V22h1l5.71,-5.71L11.41,12L15.71,7.71z" +
                "M11,5.83l1.88,1.88L11,9.59V5.83zM12.88,16.29L11,18.17v-3.76L12.88,16.29z",
        )
    }

    val Check: ImageVector by lazy {
        icon(
            "Check",
            "M9,16.17L4.83,12l-1.42,1.41L9,19L21,7l-1.41,-1.41L9,16.17z",
        )
    }

    val CheckCircle: ImageVector by lazy {
        icon(
            "CheckCircle",
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10s10,-4.48 10,-10S17.52,2 12,2z" +
                "M10,17l-5,-5l1.41,-1.41L10,14.17l7.59,-7.59L19,8L10,17z",
        )
    }

    val ChevronRight: ImageVector by lazy {
        icon(
            "ChevronRight",
            "M10,6L8.59,7.41L13.17,12l-4.58,4.59L10,18l6,-6L10,6z",
        )
    }

    val Close: ImageVector by lazy {
        icon(
            "Close",
            "M19,6.41L17.59,5L12,10.59L6.41,5L5,6.41L10.59,12L5,17.59L6.41,19L12,13.41L17.59,19L19,17.59L13.41,12L19,6.41z",
        )
    }

    val Devices: ImageVector by lazy {
        icon(
            "Devices",
            "M4,6h18V4H4C2.9,4 2,4.9 2,6v11H0v3h14v-3H4V6z" +
                "M23,8h-6c-0.55,0 -1,0.45 -1,1v10c0,0.55 0.45,1 1,1h6c0.55,0 1,-0.45 1,-1V9C24,8.45 23.55,8 23,8z" +
                "M22,17h-4v-7h4V17z",
        )
    }

    val Download: ImageVector by lazy {
        icon(
            "Download",
            "M5,20h14v-2H5V20zM19,9h-4V3H9v6H5l7,7L19,9z",
        )
    }

    val Equalizer: ImageVector by lazy {
        icon(
            "Equalizer",
            "M10,20h4V4h-4V20zM4,20h4v-8H4V20zM16,9v11h4V9H16z",
        )
    }

    val ExpandMore: ImageVector by lazy {
        icon(
            "ExpandMore",
            "M16.59,8.59L12,13.17L7.41,8.59L6,10l6,6l6,-6L16.59,8.59z",
        )
    }

    val FolderOpen: ImageVector by lazy {
        icon(
            "FolderOpen",
            "M20,6h-8l-2,-2H4C2.9,4 2.01,4.9 2.01,6L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8C22,6.9 21.1,6 20,6z" +
                "M20,18H4V8h16V18z",
        )
    }

    val GraphicEq: ImageVector by lazy {
        icon(
            "GraphicEq",
            "M7,18h2V6H7V18zM11,22h2V2h-2V22zM3,14h2v-4H3V14zM15,18h2V6h-2V18zM19,10v4h2v-4H19z",
        )
    }

    val Headphones: ImageVector by lazy {
        icon(
            "Headphones",
            "M12,3c-4.97,0 -9,4.03 -9,9v7c0,1.1 0.9,2 2,2h4v-8H5v-1c0,-3.87 3.13,-7 7,-7s7,3.13 7,7v1h-4v8h4c1.1,0 2,-0.9 2,-2v-7C21,7.03 16.97,3 12,3z",
        )
    }

    val Hearing: ImageVector by lazy {
        icon(
            "Hearing",
            "M17,20c-0.29,0 -0.56,-0.06 -0.76,-0.15c-0.71,-0.37 -1.21,-0.88 -1.71,-2.38c-0.51,-1.56 -1.47,-2.29 -2.39,-3" +
                "c-0.79,-0.61 -1.61,-1.24 -2.32,-2.53C9.29,10.98 9,9.93 9,9c0,-2.8 2.2,-5 5,-5s5,2.2 5,5h2c0,-3.93 -3.07,-7 -7,-7" +
                "S7,5.07 7,9c0,1.26 0.38,2.65 1.07,3.9c0.91,1.65 1.98,2.48 2.85,3.15c0.81,0.62 1.39,1.07 1.71,2.05" +
                "c0.6,1.82 1.37,2.84 2.73,3.55C15.9,21.9 16.45,22 17,22c2.21,0 4,-1.79 4,-4h-2C19,19.1 18.1,20 17,20z" +
                "M14,6.5c-1.38,0 -2.5,1.12 -2.5,2.5s1.12,2.5 2.5,2.5s2.5,-1.12 2.5,-2.5S15.38,6.5 14,6.5z",
        )
    }

    val Info: ImageVector by lazy {
        icon(
            "Info",
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10s10,-4.48 10,-10S17.52,2 12,2z" +
                "M13,17h-2v-6h2V17zM13,9h-2V7h2V9z",
        )
    }

    val Lock: ImageVector by lazy {
        icon(
            "Lock",
            "M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10C20,8.9 19.1,8 18,8z" +
                "M12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2s2,0.9 2,2S13.1,17 12,17zM15.1,8H8.9V6c0,-1.71 1.39,-3.1 3.1,-3.1s3.1,1.39 3.1,3.1V8z",
        )
    }

    val LockOpen: ImageVector by lazy {
        icon(
            "LockOpen",
            "M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6h1.9c0,-1.71 1.39,-3.1 3.1,-3.1s3.1,1.39 3.1,3.1v2H6c-1.1,0 -2,0.9 -2,2v10" +
                "c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10C20,8.9 19.1,8 18,8zM18,20H6V10h12V20z" +
                "M12,17c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2s-2,0.9 -2,2S10.9,17 12,17z",
        )
    }

    val NoiseAware: ImageVector by lazy {
        icon(
            "NoiseAware",
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10s10,-4.48 10,-10S17.52,2 12,2z" +
                "M12,18c-3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6s6,2.69 6,6S15.31,18 12,18z" +
                "M12,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3s3,-1.34 3,-3S13.66,9 12,9z",
        )
    }

    val NoiseControlOff: ImageVector by lazy {
        icon(
            "NoiseControlOff",
            "M12,7c2.76,0 5,2.24 5,5s-2.24,5 -5,5s-5,-2.24 -5,-5S9.24,7 12,7z" +
                "M12,5c-3.87,0 -7,3.13 -7,7s3.13,7 7,7s7,-3.13 7,-7S15.87,5 12,5z",
        )
    }

    val NotificationsActive: ImageVector by lazy {
        icon(
            "NotificationsActive",
            "M7.58,4.08L6.15,2.65C3.75,4.48 2.17,7.3 2.03,10.5h2C4.18,7.85 5.54,5.53 7.58,4.08z" +
                "M19.97,10.5h2c-0.15,-3.2 -1.73,-6.02 -4.12,-7.85l-1.42,1.43C18.45,5.53 19.82,7.85 19.97,10.5z" +
                "M18,11c0,-3.07 -1.64,-5.64 -4.5,-6.32V4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68" +
                "C7.63,5.36 6,7.92 6,11v5l-2,2v1h16v-1l-2,-2V11zM12,22c1.1,0 2,-0.9 2,-2h-4C10,21.1 10.9,22 12,22z",
        )
    }

    val Security: ImageVector by lazy {
        icon(
            "Security",
            "M12,1L3,5v6c0,5.55 3.84,10.74 9,12c5.16,-1.26 9,-6.45 9,-12V5L12,1z" +
                "M12,11.99h7c-0.53,4.12 -3.28,7.79 -7,8.94V12H5V6.3l7,-3.11V11.99z",
        )
    }

    val SportsEsports: ImageVector by lazy {
        icon(
            "SportsEsports",
            "M21.58,16.09l-1.09,-7.66C20.21,6.46 18.52,5 16.53,5H7.47C5.48,5 3.79,6.46 3.51,8.43l-1.09,7.66" +
                "C2.2,17.63 3.39,19 4.94,19c0.68,0 1.32,-0.27 1.8,-0.75L9,16h6l2.25,2.25c0.48,0.48 1.13,0.75 1.8,0.75" +
                "C20.61,19 21.8,17.63 21.58,16.09zM11,11H9v2H8v-2H6v-1h2V8h1v2h2V11z" +
                "M15,10c-0.55,0 -1,-0.45 -1,-1s0.45,-1 1,-1s1,0.45 1,1S15.55,10 15,10z" +
                "M17,13c-0.55,0 -1,-0.45 -1,-1s0.45,-1 1,-1s1,0.45 1,1S17.55,13 17,13z",
        )
    }

    val Stop: ImageVector by lazy {
        icon(
            "Stop",
            "M8,6h8c1.1,0 2,0.9 2,2v8c0,1.1 -0.9,2 -2,2H8c-1.1,0 -2,-0.9 -2,-2V8C6,6.9 6.9,6 8,6z",
        )
    }

    val SystemUpdate: ImageVector by lazy {
        icon(
            "SystemUpdate",
            "M17,1.01L7,1C5.9,1 5,1.9 5,3v18c0,1.1 0.9,2 2,2h10c1.1,0 2,-0.9 2,-2V3C19,1.9 18.1,1.01 17,1.01z" +
                "M17,19H7V5h10V19zM16,13h-3V8h-2v5H8l4,4L16,13z",
        )
    }

    val TouchApp: ImageVector by lazy {
        icon(
            "TouchApp",
            "M9,11.24V7.5C9,6.12 10.12,5 11.5,5S14,6.12 14,7.5v3.74c1.21,-0.81 2,-2.18 2,-3.74C16,5.01 13.99,3 11.5,3S7,5.01 7,7.5" +
                "C7,9.06 7.79,10.43 9,11.24zM18.84,15.87l-4.54,-2.26c-0.17,-0.07 -0.35,-0.11 -0.54,-0.11H13v-6" +
                "C13,6.67 12.33,6 11.5,6S10,6.67 10,7.5v10.74l-3.43,-0.72c-0.08,-0.01 -0.15,-0.03 -0.24,-0.03" +
                "c-0.31,0 -0.59,0.13 -0.79,0.33l-0.79,0.8l4.94,4.94C9.96,23.83 10.34,24 10.75,24h6.79c0.75,0 1.33,-0.55 1.44,-1.28" +
                "l0.75,-5.27c0.01,-0.07 0.02,-0.14 0.02,-0.2C19.75,16.63 19.37,16.09 18.84,15.87z",
        )
    }

    val VolumeUp: ImageVector by lazy {
        icon(
            "VolumeUp",
            "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05C15.48,15.29 16.5,13.77 16.5,12z" +
                "M14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77S18.01,4.14 14,3.23z",
        )
    }

    val WarningAmber: ImageVector by lazy {
        icon(
            "WarningAmber",
            "M12,5.99L19.53,19H4.47L12,5.99M12,2L1,21h22L12,2L12,2zM13,16h-2v2h2V16zM13,10h-2v4h2V10z",
        )
    }

    private fun icon(name: String, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = PathParser().parsePathString(pathData).toNodes(),
                fill = SolidColor(Color.Black),
            )
        }.build()
}
