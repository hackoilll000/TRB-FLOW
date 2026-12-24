package io.github.hackoilll000.trbflow.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight bundled Material 24dp vector icons replacing the 84 MB
 * `material-icons-extended` dependency so Debug APKs stay slim and install
 * rapidly on emulators and physical Android devices.
 */
object TrbIcons {

    private inline fun materialVector(
        name: String,
        autoMirror: Boolean = false,
        crossinline block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).apply {
        path(fill = SolidColor(Color.Black)) { block() }
    }.build()

    val Bolt: ImageVector by lazy {
        materialVector("Bolt") {
            moveTo(11f, 21f)
            horizontalLineToRelative(-1f)
            lineToRelative(1f, -7f)
            horizontalLineTo(7.5f)
            curveToRelative(-0.58f, 0f, -0.57f, -0.32f, -0.38f, -0.66f)
            lineTo(13f, 3f)
            horizontalLineToRelative(1f)
            lineToRelative(-1f, 7f)
            horizontalLineToRelative(3.5f)
            curveToRelative(0.49f, 0f, 0.56f, 0.33f, 0.47f, 0.51f)
            lineTo(11f, 21f)
            close()
        }
    }

    val Mic: ImageVector by lazy {
        materialVector("Mic") {
            moveTo(12f, 14f)
            curveToRelative(1.66f, 0f, 3f, -1.34f, 3f, -3f)
            verticalLineTo(5f)
            curveToRelative(0f, -1.66f, -1.34f, -3f, -3f, -3f)
            reflectiveCurveTo(9f, 3.34f, 9f, 5f)
            verticalLineToRelative(6f)
            curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f)
            close()
            moveTo(17.3f, 11f)
            curveToRelative(0f, 3f, -2.54f, 5.1f, -5.3f, 5.1f)
            reflectiveCurveTo(6.7f, 14f, 6.7f, 11f)
            horizontalLineTo(5f)
            curveToRelative(0f, 3.41f, 2.72f, 6.23f, 6f, 6.72f)
            verticalLineTo(21f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(-3.28f)
            curveToRelative(3.28f, -0.49f, 6f, -3.31f, 6f, -6.72f)
            horizontalLineToRelative(-1.7f)
            close()
        }
    }

    val MicOff: ImageVector by lazy {
        materialVector("MicOff") {
            moveTo(19f, 11f)
            horizontalLineToRelative(-1.7f)
            curveToRelative(0f, 0.74f, -0.16f, 1.43f, -0.43f, 2.05f)
            lineToRelative(1.23f, 1.23f)
            curveToRelative(0.56f, -0.98f, 0.9f, -2.09f, 0.9f, -3.28f)
            close()
            moveTo(14.98f, 11.17f)
            curveToRelative(0f, -0.06f, 0.02f, -0.11f, 0.02f, -0.17f)
            verticalLineTo(5f)
            curveToRelative(0f, -1.66f, -1.34f, -3f, -3f, -3f)
            reflectiveCurveTo(9f, 3.34f, 9f, 5f)
            verticalLineToRelative(0.18f)
            lineToRelative(5.98f, 5.99f)
            close()
            moveTo(4.27f, 3f)
            lineTo(3f, 4.27f)
            lineToRelative(6.01f, 6.01f)
            verticalLineTo(11f)
            curveToRelative(0f, 1.66f, 1.33f, 3f, 2.99f, 3f)
            curveToRelative(0.22f, 0f, 0.44f, -0.03f, 0.65f, -0.08f)
            lineToRelative(1.66f, 1.66f)
            curveToRelative(-0.71f, 0.33f, -1.5f, 0.52f, -2.31f, 0.52f)
            curveToRelative(-2.76f, 0f, -5.3f, -2.1f, -5.3f, -5.1f)
            horizontalLineTo(5f)
            curveToRelative(0f, 3.41f, 2.72f, 6.23f, 6f, 6.72f)
            verticalLineTo(21f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(-3.28f)
            curveToRelative(0.91f, -0.13f, 1.77f, -0.45f, 2.54f, -0.9f)
            lineTo(19.73f, 21f)
            lineTo(21f, 19.73f)
            lineTo(4.27f, 3f)
            close()
        }
    }

    val Stop: ImageVector by lazy {
        materialVector("Stop") {
            moveTo(6f, 6f)
            horizontalLineToRelative(12f)
            verticalLineToRelative(12f)
            horizontalLineTo(6f)
            close()
        }
    }

    val Pause: ImageVector by lazy {
        materialVector("Pause") {
            moveTo(6f, 19f)
            horizontalLineToRelative(4f)
            verticalLineTo(5f)
            horizontalLineTo(6f)
            verticalLineToRelative(14f)
            close()
            moveTo(14f, 5f)
            verticalLineToRelative(14f)
            horizontalLineToRelative(4f)
            verticalLineTo(5f)
            horizontalLineToRelative(-4f)
            close()
        }
    }

    val CloudDownload: ImageVector by lazy {
        materialVector("CloudDownload") {
            moveTo(19.35f, 10.04f)
            curveTo(18.67f, 6.59f, 15.64f, 4f, 12f, 4f)
            curveTo(9.11f, 4f, 6.6f, 5.64f, 5.35f, 8.04f)
            curveTo(2.34f, 8.36f, 0f, 10.91f, 0f, 14f)
            curveToRelative(0f, 3.31f, 2.69f, 6f, 6f, 6f)
            horizontalLineToRelative(13f)
            curveToRelative(2.76f, 0f, 5f, -2.24f, 5f, -5f)
            curveToRelative(0f, -2.64f, -2.05f, -4.78f, -4.65f, -4.96f)
            close()
            moveTo(17f, 13f)
            lineToRelative(-5f, 5f)
            lineToRelative(-5f, -5f)
            horizontalLineToRelative(3f)
            verticalLineTo(9f)
            horizontalLineToRelative(4f)
            verticalLineToRelative(4f)
            horizontalLineToRelative(3f)
            close()
        }
    }

    val Download: ImageVector by lazy {
        materialVector("Download") {
            moveTo(5f, 20f)
            horizontalLineToRelative(14f)
            verticalLineToRelative(-2f)
            horizontalLineTo(5f)
            verticalLineToRelative(2f)
            close()
            moveTo(19f, 9f)
            horizontalLineToRelative(-4f)
            verticalLineTo(3f)
            horizontalLineTo(9f)
            verticalLineToRelative(6f)
            horizontalLineTo(5f)
            lineToRelative(7f, 7f)
            lineToRelative(7f, -7f)
            close()
        }
    }

    val Layers: ImageVector by lazy {
        materialVector("Layers") {
            moveTo(11.99f, 18.54f)
            lineToRelative(-7.37f, -5.73f)
            lineTo(3f, 14.07f)
            lineToRelative(9f, 7f)
            lineToRelative(9f, -7f)
            lineToRelative(-1.63f, -1.27f)
            lineToRelative(-7.38f, 5.74f)
            close()
            moveTo(12f, 16f)
            lineToRelative(7.36f, -5.73f)
            lineTo(21f, 9f)
            lineToRelative(-9f, -7f)
            lineToRelative(-9f, 7f)
            lineToRelative(1.63f, 1.27f)
            lineTo(12f, 16f)
            close()
        }
    }

    val Terminal: ImageVector by lazy {
        materialVector("Terminal") {
            moveTo(20f, 4f)
            horizontalLineTo(4f)
            curveTo(2.89f, 4f, 2f, 4.9f, 2f, 6f)
            verticalLineToRelative(12f)
            curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
            horizontalLineToRelative(16f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(6f)
            curveToRelative(0f, -1.1f, -0.89f, -2f, -2f, -2f)
            close()
            moveTo(20f, 18f)
            horizontalLineTo(4f)
            verticalLineTo(8f)
            horizontalLineToRelative(16f)
            verticalLineToRelative(10f)
            close()
            moveTo(18f, 17f)
            horizontalLineToRelative(-6f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(6f)
            verticalLineToRelative(2f)
            close()
            moveTo(7.5f, 17f)
            lineToRelative(-1.41f, -1.41f)
            lineTo(8.67f, 13f)
            lineToRelative(-2.59f, -2.59f)
            lineTo(7.5f, 9f)
            lineToRelative(4f, 4f)
            lineToRelative(-4f, 4f)
            close()
        }
    }

    val RecordVoiceOver: ImageVector by lazy {
        materialVector("RecordVoiceOver") {
            moveTo(9f, 9f)
            moveToRelative(-4f, 0f)
            arcToRelative(4f, 4f, 0f, true, true, 8f, 0f)
            arcToRelative(4f, 4f, 0f, true, true, -8f, 0f)
            moveTo(9f, 15f)
            curveToRelative(-2.67f, 0f, -8f, 1.34f, -8f, 4f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(16f)
            verticalLineToRelative(-2f)
            curveToRelative(0f, -2.66f, -5.33f, -4f, -8f, -4f)
            close()
            moveTo(16.76f, 5.36f)
            lineToRelative(-1.68f, 1.69f)
            curveToRelative(0.84f, 1.18f, 0.84f, 2.71f, 0f, 3.89f)
            lineToRelative(1.68f, 1.69f)
            curveToRelative(2.02f, -2.02f, 2.02f, -5.07f, 0f, -7.27f)
            close()
            moveTo(20.07f, 2f)
            lineToRelative(-1.63f, 1.63f)
            curveToRelative(2.77f, 3.02f, 2.77f, 7.56f, 0f, 10.74f)
            lineTo(20.07f, 16f)
            curveToRelative(3.9f, -3.89f, 3.91f, -9.95f, 0f, -14f)
            close()
        }
    }

    val Visibility: ImageVector by lazy {
        materialVector("Visibility") {
            moveTo(12f, 4.5f)
            curveTo(7f, 4.5f, 2.73f, 7.61f, 1f, 12f)
            curveToRelative(1.73f, 4.39f, 6f, 7.5f, 11f, 7.5f)
            reflectiveCurveToRelative(9.27f, -3.11f, 11f, -7.5f)
            curveToRelative(-1.73f, -4.39f, -6f, -7.5f, -11f, -7.5f)
            close()
            moveTo(12f, 17f)
            curveToRelative(-2.76f, 0f, -5f, -2.24f, -5f, -5f)
            reflectiveCurveToRelative(2.24f, -5f, 5f, -5f)
            reflectiveCurveToRelative(5f, 2.24f, 5f, 5f)
            reflectiveCurveToRelative(-2.24f, 5f, -5f, 5f)
            close()
            moveTo(12f, 9f)
            curveToRelative(-1.66f, 0f, -3f, 1.34f, -3f, 3f)
            reflectiveCurveToRelative(1.34f, 3f, 3f, 3f)
            reflectiveCurveToRelative(3f, -1.34f, 3f, -3f)
            reflectiveCurveToRelative(-1.34f, -3f, -3f, -3f)
            close()
        }
    }

    val Security: ImageVector by lazy {
        materialVector("Security") {
            moveTo(12f, 1f)
            lineTo(3f, 5f)
            verticalLineToRelative(6f)
            curveToRelative(0f, 5.55f, 3.84f, 10.74f, 9f, 12f)
            curveToRelative(5.16f, -1.26f, 9f, -6.45f, 9f, -12f)
            verticalLineTo(5f)
            lineToRelative(-9f, -4f)
            close()
            moveTo(12f, 11.99f)
            horizontalLineToRelative(7f)
            curveToRelative(-0.53f, 4.12f, -3.28f, 7.79f, -7f, 8.94f)
            verticalLineTo(12f)
            horizontalLineTo(5f)
            verticalLineTo(6.3f)
            lineToRelative(7f, -3.11f)
            verticalLineToRelative(8.8f)
            close()
        }
    }

    val Shield: ImageVector by lazy {
        materialVector("Shield") {
            moveTo(12f, 1f)
            lineTo(3f, 5f)
            verticalLineToRelative(6f)
            curveToRelative(0f, 5.55f, 3.84f, 10.74f, 9f, 12f)
            curveToRelative(5.16f, -1.26f, 9f, -6.45f, 9f, -12f)
            verticalLineTo(5f)
            lineToRelative(-9f, -4f)
            close()
        }
    }

    val GridView: ImageVector by lazy {
        materialVector("GridView") {
            moveTo(3f, 3f)
            horizontalLineToRelative(8f)
            verticalLineToRelative(8f)
            horizontalLineTo(3f)
            close()
            moveTo(13f, 3f)
            horizontalLineToRelative(8f)
            verticalLineToRelative(8f)
            horizontalLineToRelative(-8f)
            close()
            moveTo(3f, 13f)
            horizontalLineToRelative(8f)
            verticalLineToRelative(8f)
            horizontalLineTo(3f)
            close()
            moveTo(13f, 13f)
            horizontalLineToRelative(8f)
            verticalLineToRelative(8f)
            horizontalLineToRelative(-8f)
            close()
        }
    }

    val AdsClick: ImageVector by lazy {
        materialVector("AdsClick") {
            moveTo(11.71f, 17.99f)
            curveTo(8.53f, 17.84f, 6f, 15.22f, 6f, 12f)
            curveToRelative(0f, -3.31f, 2.69f, -6f, 6f, -6f)
            curveToRelative(3.22f, 0f, 5.84f, 2.53f, 5.99f, 5.71f)
            lineToRelative(-2.1f, -0.63f)
            curveTo(15.48f, 9.31f, 13.89f, 8f, 12f, 8f)
            curveToRelative(-2.21f, 0f, -4f, 1.79f, -4f, 4f)
            curveToRelative(0f, 1.89f, 1.31f, 3.48f, 3.08f, 3.89f)
            lineToRelative(0.63f, 2.1f)
            close()
            moveTo(22f, 12f)
            curveToRelative(0f, 0.3f, -0.01f, 0.6f, -0.04f, 0.9f)
            lineToRelative(-1.97f, -0.59f)
            curveToRelative(0.01f, -0.1f, 0.01f, -0.21f, 0.01f, -0.31f)
            curveToRelative(0f, -4.42f, -3.58f, -8f, -8f, -8f)
            reflectiveCurveToRelative(-8f, 3.58f, -8f, 8f)
            reflectiveCurveToRelative(3.58f, 8f, 8f, 8f)
            curveToRelative(0.1f, 0f, 0.21f, 0f, 0.31f, -0.01f)
            lineToRelative(0.59f, 1.97f)
            curveToRelative(-0.3f, 0.03f, -0.6f, 0.04f, -0.9f, 0.04f)
            curveToRelative(-5.52f, 0f, -10f, -4.48f, -10f, -10f)
            reflectiveCurveTo(6.48f, 2f, 12f, 2f)
            reflectiveCurveToRelative(10f, 4.48f, 10f, 10f)
            close()
            moveTo(15.02f, 15.02f)
            lineTo(12f, 12f)
            lineToRelative(1.41f, 8.49f)
            lineToRelative(1.61f, -2.51f)
            lineToRelative(3.28f, 3.28f)
            lineToRelative(1.41f, -1.41f)
            lineToRelative(-3.28f, -3.28f)
            lineToRelative(2.51f, -1.61f)
            lineToRelative(-3.92f, 0.06f)
            close()
        }
    }

    val Memory: ImageVector by lazy {
        materialVector("Memory") {
            moveTo(15f, 9f)
            horizontalLineTo(9f)
            verticalLineToRelative(6f)
            horizontalLineToRelative(6f)
            verticalLineTo(9f)
            close()
            moveTo(13f, 13f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(2f)
            close()
            moveTo(21f, 11f)
            verticalLineTo(9f)
            horizontalLineToRelative(-2f)
            verticalLineTo(7f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            horizontalLineToRelative(-2f)
            verticalLineTo(3f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(-2f)
            verticalLineTo(3f)
            horizontalLineTo(9f)
            verticalLineToRelative(2f)
            horizontalLineTo(7f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            verticalLineToRelative(2f)
            horizontalLineTo(3f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(2f)
            horizontalLineTo(3f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(2f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(2f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(2f)
            close()
            moveTo(17f, 17f)
            horizontalLineTo(7f)
            verticalLineTo(7f)
            horizontalLineToRelative(10f)
            verticalLineToRelative(10f)
            close()
        }
    }

    val AccessibilityNew: ImageVector by lazy {
        materialVector("AccessibilityNew") {
            moveTo(20.5f, 6f)
            curveToRelative(-2.61f, 0.7f, -5.67f, 1f, -8.5f, 1f)
            reflectiveCurveTo(6.11f, 6.7f, 3.5f, 6f)
            lineTo(3f, 8f)
            curveToRelative(1.86f, 0.5f, 4f, 0.83f, 6f, 1f)
            verticalLineToRelative(13f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(-6f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(6f)
            horizontalLineToRelative(2f)
            verticalLineTo(9f)
            curveToRelative(2f, -0.17f, 4.14f, -0.5f, 6f, -1f)
            lineToRelative(-0.5f, -2f)
            close()
            moveTo(12f, 6f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
            reflectiveCurveToRelative(-2f, 0.9f, -2f, 2f)
            reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
            close()
        }
    }

    val AutoFixHigh: ImageVector by lazy {
        materialVector("AutoFixHigh") {
            moveTo(7.5f, 5.6f)
            lineTo(10f, 7f)
            lineTo(8.6f, 4.5f)
            lineTo(10f, 2f)
            lineTo(7.5f, 3.4f)
            lineTo(5f, 2f)
            lineToRelative(1.4f, 2.5f)
            lineTo(5f, 7f)
            close()
            moveTo(19.5f, 15.4f)
            lineTo(17f, 14f)
            lineToRelative(1.4f, 2.5f)
            lineTo(17f, 19f)
            lineToRelative(2.5f, -1.4f)
            lineTo(22f, 19f)
            lineToRelative(-1.4f, -2.5f)
            lineTo(22f, 14f)
            close()
            moveTo(22f, 2f)
            lineToRelative(-2.5f, 1.4f)
            lineTo(17f, 2f)
            lineToRelative(1.4f, 2.5f)
            lineTo(17f, 7f)
            lineToRelative(2.5f, -1.4f)
            lineTo(22f, 7f)
            lineToRelative(-1.4f, -2.5f)
            close()
            moveTo(14.37f, 7.29f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
            lineTo(1.29f, 18.96f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
            lineToRelative(2.34f, 2.34f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
            lineTo(16.7f, 11.05f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
            lineToRelative(-2.33f, -2.35f)
            close()
            moveTo(13.34f, 12.78f)
            lineToRelative(-2.12f, -2.12f)
            lineToRelative(2.44f, -2.44f)
            lineToRelative(2.12f, 2.12f)
            lineToRelative(-2.44f, 2.44f)
            close()
        }
    }

    val BatteryChargingFull: ImageVector by lazy {
        materialVector("BatteryChargingFull") {
            moveTo(15.67f, 4f)
            horizontalLineTo(14f)
            verticalLineTo(2f)
            horizontalLineToRelative(-4f)
            verticalLineToRelative(2f)
            horizontalLineTo(8.33f)
            curveTo(7.6f, 4f, 7f, 4.6f, 7f, 5.33f)
            verticalLineToRelative(15.33f)
            curveTo(7f, 21.4f, 7.6f, 22f, 8.33f, 22f)
            horizontalLineToRelative(7.33f)
            curveToRelative(0.74f, 0f, 1.34f, -0.6f, 1.34f, -1.33f)
            verticalLineTo(5.33f)
            curveTo(17f, 4.6f, 16.4f, 4f, 15.67f, 4f)
            close()
            moveTo(11f, 20f)
            verticalLineToRelative(-5.5f)
            horizontalLineTo(9f)
            lineTo(13f, 7f)
            verticalLineToRelative(5.5f)
            horizontalLineToRelative(2f)
            lineTo(11f, 20f)
            close()
        }
    }

    val Screenshot: ImageVector by lazy {
        materialVector("Screenshot") {
            moveTo(17f, 1.01f)
            lineTo(7f, 1f)
            curveTo(5.9f, 1f, 5f, 1.9f, 5f, 3f)
            verticalLineToRelative(18f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(10f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(3f)
            curveToRelative(0f, -1.1f, -0.9f, -1.99f, -2f, -1.99f)
            close()
            moveTo(17f, 18f)
            horizontalLineTo(7f)
            verticalLineTo(6f)
            horizontalLineToRelative(10f)
            verticalLineToRelative(12f)
            close()
            moveTo(9.5f, 8.5f)
            horizontalLineTo(12f)
            verticalLineTo(7f)
            horizontalLineTo(8f)
            verticalLineToRelative(4f)
            horizontalLineToRelative(1.5f)
            verticalLineTo(8.5f)
            close()
            moveTo(12f, 17f)
            horizontalLineToRelative(4f)
            verticalLineToRelative(-4f)
            horizontalLineToRelative(-1.5f)
            verticalLineToRelative(2.5f)
            horizontalLineTo(12f)
            verticalLineTo(17f)
            close()
        }
    }

    val AdminPanelSettings: ImageVector by lazy {
        materialVector("AdminPanelSettings") {
            moveTo(17f, 11f)
            curveToRelative(0.34f, 0f, 0.67f, 0.04f, 1f, 0.09f)
            verticalLineTo(6.27f)
            lineTo(10.5f, 3f)
            lineTo(3f, 6.27f)
            verticalLineToRelative(4.91f)
            curveToRelative(0f, 4.54f, 3.2f, 8.79f, 7.5f, 9.82f)
            curveToRelative(0.55f, -0.13f, 1.08f, -0.32f, 1.6f, -0.55f)
            curveTo(11.41f, 19.47f, 11f, 18.28f, 11f, 17f)
            curveToRelative(0f, -3.31f, 2.69f, -6f, 6f, -6f)
            close()
            moveTo(17f, 13f)
            curveToRelative(-2.21f, 0f, -4f, 1.79f, -4f, 4f)
            reflectiveCurveToRelative(1.79f, 4f, 4f, 4f)
            reflectiveCurveToRelative(4f, -1.79f, 4f, -4f)
            reflectiveCurveToRelative(-1.79f, -4f, -4f, -4f)
            close()
        }
    }

    val OpenInNew: ImageVector by lazy {
        materialVector("OpenInNew", autoMirror = true) {
            moveTo(19f, 19f)
            horizontalLineTo(5f)
            verticalLineTo(5f)
            horizontalLineToRelative(7f)
            verticalLineTo(3f)
            horizontalLineTo(5f)
            curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f)
            verticalLineToRelative(14f)
            curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
            horizontalLineToRelative(14f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineToRelative(-7f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(7f)
            close()
            moveTo(14f, 3f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(3.59f)
            lineToRelative(-9.83f, 9.83f)
            lineToRelative(1.41f, 1.41f)
            lineTo(19f, 6.41f)
            verticalLineTo(10f)
            horizontalLineToRelative(2f)
            verticalLineTo(3f)
            horizontalLineToRelative(-7f)
            close()
        }
    }

    val Block: ImageVector by lazy {
        materialVector("Block") {
            moveTo(12f, 2f)
            curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
            reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
            reflectiveCurveToRelative(10f, -4.48f, 10f, -10f)
            reflectiveCurveTo(17.52f, 2f, 12f, 2f)
            close()
            moveTo(4f, 12f)
            curveToRelative(0f, -4.42f, 3.58f, -8f, 8f, -8f)
            curveToRelative(1.85f, 0f, 3.55f, 0.63f, 4.9f, 1.69f)
            lineTo(5.69f, 16.9f)
            curveTo(4.63f, 15.55f, 4f, 13.85f, 4f, 12f)
            close()
            moveTo(12f, 20f)
            curveToRelative(-1.85f, 0f, -3.55f, -0.63f, -4.9f, -1.69f)
            lineTo(18.31f, 7.1f)
            curveTo(19.37f, 8.45f, 20f, 10.15f, 20f, 12f)
            curveToRelative(0f, 4.42f, -3.58f, 8f, -8f, 8f)
            close()
        }
    }

    val GppBad: ImageVector by lazy {
        materialVector("GppBad") {
            moveTo(12f, 2f)
            lineTo(4f, 5f)
            verticalLineToRelative(6.09f)
            curveToRelative(0f, 5.05f, 3.41f, 9.76f, 8f, 10.91f)
            curveToRelative(4.59f, -1.15f, 8f, -5.86f, 8f, -10.91f)
            verticalLineTo(5f)
            lineToRelative(-8f, -3f)
            close()
            moveTo(15.5f, 14.09f)
            lineTo(14.09f, 15.5f)
            lineTo(12f, 13.41f)
            lineTo(9.91f, 15.5f)
            lineTo(8.5f, 14.09f)
            lineTo(10.59f, 12f)
            lineTo(8.5f, 9.91f)
            lineTo(9.91f, 8.5f)
            lineTo(12f, 10.59f)
            lineTo(14.09f, 8.5f)
            lineTo(15.5f, 9.91f)
            lineTo(13.41f, 12f)
            lineToRelative(2.09f, 2.09f)
            close()
        }
    }

    val NewReleases: ImageVector by lazy {
        materialVector("NewReleases") {
            moveTo(23f, 12f)
            lineToRelative(-2.44f, -2.78f)
            lineToRelative(0.34f, -3.68f)
            lineToRelative(-3.61f, -0.82f)
            lineToRelative(-1.89f, -3.18f)
            lineTo(12f, 3f)
            lineTo(8.6f, 1.54f)
            lineTo(6.71f, 4.72f)
            lineToRelative(-3.61f, 0.81f)
            lineToRelative(0.34f, 3.68f)
            lineTo(1f, 12f)
            lineToRelative(2.44f, 2.78f)
            lineToRelative(-0.34f, 3.69f)
            lineToRelative(3.61f, 0.82f)
            lineToRelative(1.89f, 3.18f)
            lineTo(12f, 21f)
            lineToRelative(3.4f, 1.46f)
            lineToRelative(1.89f, -3.18f)
            lineToRelative(3.61f, -0.82f)
            lineToRelative(-0.34f, -3.68f)
            lineTo(23f, 12f)
            close()
            moveTo(13f, 17f)
            horizontalLineToRelative(-2f)
            verticalLineToRelative(-2f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(2f)
            close()
            moveTo(13f, 13f)
            horizontalLineToRelative(-2f)
            verticalLineTo(7f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(6f)
            close()
        }
    }

    val History: ImageVector by lazy {
        materialVector("History") {
            moveTo(13f, 3f)
            curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f)
            horizontalLineTo(1f)
            lineToRelative(3.89f, 3.89f)
            lineToRelative(0.07f, 0.14f)
            lineTo(9f, 12f)
            horizontalLineTo(6f)
            curveToRelative(0f, -3.87f, 3.13f, -7f, 7f, -7f)
            reflectiveCurveToRelative(7f, 3.13f, 7f, 7f)
            reflectiveCurveToRelative(-3.13f, 7f, -7f, 7f)
            curveToRelative(-1.93f, 0f, -3.68f, -0.79f, -4.94f, -2.06f)
            lineToRelative(-1.42f, 1.42f)
            curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
            curveToRelative(4.97f, 0f, 9f, -4.03f, 9f, -9f)
            reflectiveCurveToRelative(-4.03f, -9f, -9f, -9f)
            close()
            moveTo(12f, 8f)
            verticalLineToRelative(5f)
            lineToRelative(4.28f, 2.54f)
            lineToRelative(0.72f, -1.21f)
            lineToRelative(-3.5f, -2.08f)
            verticalLineTo(8f)
            horizontalLineTo(12f)
            close()
        }
    }

    val Code: ImageVector by lazy {
        materialVector("Code") {
            moveTo(9.4f, 16.6f)
            lineTo(4.8f, 12f)
            lineToRelative(4.6f, -4.6f)
            lineTo(8f, 6f)
            lineToRelative(-6f, 6f)
            lineToRelative(6f, 6f)
            lineToRelative(1.4f, -1.4f)
            close()
            moveTo(14.6f, 16.6f)
            lineToRelative(4.6f, -4.6f)
            lineToRelative(-4.6f, -4.6f)
            lineTo(16f, 6f)
            lineToRelative(6f, 6f)
            lineToRelative(-6f, 6f)
            lineToRelative(-1.4f, -1.4f)
            close()
        }
    }

    val Key: ImageVector by lazy {
        materialVector("Key") {
            moveTo(12.65f, 10f)
            curveTo(11.83f, 7.67f, 9.61f, 6f, 7f, 6f)
            curveToRelative(-3.31f, 0f, -6f, 2.69f, -6f, 6f)
            reflectiveCurveToRelative(2.69f, 6f, 6f, 6f)
            curveToRelative(2.61f, 0f, 4.83f, -1.67f, 5.65f, -4f)
            horizontalLineTo(17f)
            verticalLineToRelative(4f)
            horizontalLineToRelative(4f)
            verticalLineToRelative(-4f)
            horizontalLineToRelative(2f)
            verticalLineToRelative(-4f)
            horizontalLineTo(12.65f)
            close()
            moveTo(7f, 14f)
            curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f)
            reflectiveCurveToRelative(0.9f, -2f, 2f, -2f)
            reflectiveCurveToRelative(2f, 0.9f, 2f, 2f)
            reflectiveCurveToRelative(-0.9f, 2f, -2f, 2f)
            close()
        }
    }

    val RocketLaunch: ImageVector by lazy {
        materialVector("RocketLaunch") {
            moveTo(9.19f, 6.35f)
            curveToRelative(-2.04f, 2.29f, -3.44f, 5.58f, -3.57f, 5.89f)
            lineTo(2f, 10.69f)
            lineToRelative(4.05f, -4.05f)
            curveToRelative(0.47f, -0.47f, 1.15f, -0.68f, 1.81f, -0.55f)
            lineToRelative(1.33f, 0.26f)
            close()
            moveTo(11.17f, 17f)
            reflectiveCurveToRelative(3.74f, -1.55f, 5.89f, -3.7f)
            curveToRelative(5.4f, -5.4f, 4.5f, -9.62f, 4.21f, -10.57f)
            curveToRelative(-0.95f, -0.3f, -5.17f, -1.19f, -10.57f, 4.21f)
            curveTo(8.55f, 9.09f, 7f, 12.83f, 7f, 12.83f)
            lineTo(11.17f, 17f)
            close()
            moveTo(17.65f, 14.81f)
            curveToRelative(-2.29f, 2.04f, -5.58f, 3.44f, -5.89f, 3.57f)
            lineTo(13.31f, 22f)
            lineToRelative(4.05f, -4.05f)
            curveToRelative(0.47f, -0.47f, 0.68f, -1.15f, 0.55f, -1.81f)
            lineToRelative(-0.26f, -1.33f)
            close()
            moveTo(16f, 8f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            reflectiveCurveToRelative(-2f, 0.9f, -2f, 2f)
            reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
            reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
            close()
        }
    }
}
