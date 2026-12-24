package com.luna.android.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object LunaIcons {
    val ShowChart: ImageVector by lazy {
        icon("ShowChart") {
            moveTo(3.5f, 18.49f)
            lineTo(9.5f, 12.48f)
            lineTo(13.5f, 16.48f)
            lineTo(22.0f, 6.92f)
            lineTo(20.59f, 5.51f)
            lineTo(13.5f, 13.48f)
            lineTo(9.5f, 9.48f)
            lineTo(2.0f, 16.99f)
            close()
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            moveTo(10.0f, 4.0f)
            horizontalLineTo(4.0f)
            curveTo(2.9f, 4.0f, 2.01f, 4.9f, 2.01f, 6.0f)
            lineTo(2.0f, 18.0f)
            curveTo(2.0f, 19.1f, 2.9f, 20.0f, 4.0f, 20.0f)
            horizontalLineTo(20.0f)
            curveTo(21.1f, 20.0f, 22.0f, 19.1f, 22.0f, 18.0f)
            verticalLineTo(8.0f)
            curveTo(22.0f, 6.9f, 21.1f, 6.0f, 20.0f, 6.0f)
            horizontalLineTo(12.0f)
            lineTo(10.0f, 4.0f)
            close()
        }
    }

    val FolderOpen: ImageVector by lazy {
        icon("FolderOpen") {
            moveTo(20.0f, 6.0f)
            horizontalLineTo(12.0f)
            lineTo(10.0f, 4.0f)
            horizontalLineTo(4.0f)
            curveTo(2.9f, 4.0f, 2.01f, 4.9f, 2.01f, 6.0f)
            lineTo(2.0f, 18.0f)
            curveTo(2.0f, 19.1f, 2.9f, 20.0f, 4.0f, 20.0f)
            horizontalLineTo(20.0f)
            curveTo(21.1f, 20.0f, 22.0f, 19.1f, 22.0f, 18.0f)
            verticalLineTo(8.0f)
            curveTo(22.0f, 6.9f, 21.1f, 6.0f, 20.0f, 6.0f)
            close()
            moveTo(20.0f, 18.0f)
            horizontalLineTo(4.0f)
            verticalLineTo(8.0f)
            horizontalLineTo(20.0f)
            verticalLineTo(18.0f)
            close()
        }
    }

    val ContentPaste: ImageVector by lazy {
        icon("ContentPaste") {
            moveTo(19.0f, 2.0f)
            horizontalLineTo(14.82f)
            curveTo(14.4f, 0.84f, 13.3f, 0.0f, 12.0f, 0.0f)
            curveTo(10.7f, 0.0f, 9.6f, 0.84f, 9.18f, 2.0f)
            horizontalLineTo(5.0f)
            curveTo(3.9f, 2.0f, 3.0f, 2.9f, 3.0f, 4.0f)
            verticalLineTo(20.0f)
            curveTo(3.0f, 21.1f, 3.9f, 22.0f, 5.0f, 22.0f)
            horizontalLineTo(19.0f)
            curveTo(20.1f, 22.0f, 21.0f, 21.1f, 21.0f, 20.0f)
            verticalLineTo(4.0f)
            curveTo(21.0f, 2.9f, 20.1f, 2.0f, 19.0f, 2.0f)
            close()
            moveTo(12.0f, 2.0f)
            curveTo(12.55f, 2.0f, 13.0f, 2.45f, 13.0f, 3.0f)
            reflectiveCurveTo(12.55f, 4.0f, 12.0f, 4.0f)
            reflectiveCurveTo(11.0f, 3.55f, 11.0f, 3.0f)
            reflectiveCurveTo(11.45f, 2.0f, 12.0f, 2.0f)
            close()
            moveTo(19.0f, 20.0f)
            horizontalLineTo(5.0f)
            verticalLineTo(4.0f)
            horizontalLineTo(7.0f)
            verticalLineTo(7.0f)
            horizontalLineTo(17.0f)
            verticalLineTo(4.0f)
            horizontalLineTo(19.0f)
            verticalLineTo(20.0f)
            close()
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            moveTo(19.0f, 9.0f)
            horizontalLineTo(15.0f)
            verticalLineTo(3.0f)
            horizontalLineTo(9.0f)
            verticalLineTo(9.0f)
            horizontalLineTo(5.0f)
            lineTo(12.0f, 16.0f)
            lineTo(19.0f, 9.0f)
            close()
            moveTo(5.0f, 18.0f)
            verticalLineTo(20.0f)
            horizontalLineTo(19.0f)
            verticalLineTo(18.0f)
            horizontalLineTo(5.0f)
            close()
        }
    }

    val Videocam: ImageVector by lazy {
        icon("Videocam") {
            moveTo(17.0f, 10.5f)
            verticalLineTo(7.0f)
            curveTo(17.0f, 6.45f, 16.55f, 6.0f, 16.0f, 6.0f)
            horizontalLineTo(4.0f)
            curveTo(3.45f, 6.0f, 3.0f, 6.45f, 3.0f, 7.0f)
            verticalLineTo(17.0f)
            curveTo(3.0f, 17.55f, 3.45f, 18.0f, 4.0f, 18.0f)
            horizontalLineTo(16.0f)
            curveTo(16.55f, 18.0f, 17.0f, 17.55f, 17.0f, 17.0f)
            verticalLineTo(13.5f)
            lineTo(21.0f, 17.5f)
            verticalLineTo(6.5f)
            lineTo(17.0f, 10.5f)
            close()
        }
    }

    val Image: ImageVector by lazy {
        icon("Image") {
            moveTo(21.0f, 19.0f)
            verticalLineTo(5.0f)
            curveTo(21.0f, 3.9f, 20.1f, 3.0f, 19.0f, 3.0f)
            horizontalLineTo(5.0f)
            curveTo(3.9f, 3.0f, 3.0f, 3.9f, 3.0f, 5.0f)
            verticalLineTo(19.0f)
            curveTo(3.0f, 20.1f, 3.9f, 21.0f, 5.0f, 21.0f)
            horizontalLineTo(19.0f)
            curveTo(20.1f, 21.0f, 21.0f, 20.1f, 21.0f, 19.0f)
            close()
            moveTo(8.5f, 13.5f)
            lineTo(11.0f, 16.51f)
            lineTo(14.5f, 12.0f)
            lineTo(19.0f, 18.0f)
            horizontalLineTo(5.0f)
            lineTo(8.5f, 13.5f)
            close()
        }
    }

    val Movie: ImageVector by lazy {
        icon("Movie") {
            moveTo(18.0f, 4.0f)
            lineTo(20.0f, 8.0f)
            horizontalLineTo(17.0f)
            lineTo(15.0f, 4.0f)
            horizontalLineTo(13.0f)
            lineTo(15.0f, 8.0f)
            horizontalLineTo(12.0f)
            lineTo(10.0f, 4.0f)
            horizontalLineTo(8.0f)
            lineTo(10.0f, 8.0f)
            horizontalLineTo(7.0f)
            lineTo(5.0f, 4.0f)
            horizontalLineTo(4.0f)
            curveTo(2.9f, 4.0f, 2.01f, 4.9f, 2.01f, 6.0f)
            lineTo(2.0f, 18.0f)
            curveTo(2.0f, 19.1f, 2.9f, 20.0f, 4.0f, 20.0f)
            horizontalLineTo(20.0f)
            curveTo(21.1f, 20.0f, 22.0f, 19.1f, 22.0f, 18.0f)
            verticalLineTo(4.0f)
            horizontalLineTo(18.0f)
            close()
        }
    }

    val InsertDriveFile: ImageVector by lazy {
        icon("InsertDriveFile") {
            moveTo(6.0f, 2.0f)
            curveTo(4.9f, 2.0f, 4.01f, 2.9f, 4.01f, 4.0f)
            lineTo(4.0f, 20.0f)
            curveTo(4.0f, 21.1f, 4.89f, 22.0f, 5.99f, 22.0f)
            horizontalLineTo(18.0f)
            curveTo(19.1f, 22.0f, 20.0f, 21.1f, 20.0f, 20.0f)
            verticalLineTo(8.0f)
            lineTo(14.0f, 2.0f)
            horizontalLineTo(6.0f)
            close()
            moveTo(13.0f, 9.0f)
            verticalLineTo(3.5f)
            lineTo(18.5f, 9.0f)
            horizontalLineTo(13.0f)
            close()
        }
    }

    val DarkMode: ImageVector by lazy {
        icon("DarkMode") {
            moveTo(12.0f, 3.0f)
            curveTo(7.03f, 3.0f, 3.0f, 7.03f, 3.0f, 12.0f)
            reflectiveCurveTo(7.03f, 21.0f, 12.0f, 21.0f)
            curveTo(16.97f, 21.0f, 21.0f, 16.97f, 21.0f, 12.0f)
            curveTo(21.0f, 11.54f, 20.96f, 11.08f, 20.9f, 10.64f)
            curveTo(19.92f, 12.01f, 18.32f, 12.9f, 16.5f, 12.9f)
            curveTo(13.52f, 12.9f, 11.1f, 10.48f, 11.1f, 7.5f)
            curveTo(11.1f, 5.69f, 11.99f, 4.08f, 13.36f, 3.1f)
            curveTo(12.92f, 3.04f, 12.46f, 3.0f, 12.0f, 3.0f)
            close()
        }
    }

    val Language: ImageVector by lazy {
        icon("Language") {
            moveTo(11.99f, 2.0f)
            curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
            reflectiveCurveTo(6.47f, 22.0f, 11.99f, 22.0f)
            curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
            reflectiveCurveTo(17.52f, 2.0f, 11.99f, 2.0f)
            close()
            moveTo(18.92f, 8.0f)
            horizontalLineTo(15.97f)
            curveTo(15.65f, 6.75f, 15.19f, 5.55f, 14.59f, 4.44f)
            curveTo(16.43f, 5.07f, 17.96f, 6.35f, 18.92f, 8.0f)
            close()
            moveTo(12.0f, 4.04f)
            curveTo(12.83f, 5.24f, 13.48f, 6.57f, 13.91f, 8.0f)
            horizontalLineTo(10.09f)
            curveTo(10.52f, 6.57f, 11.17f, 5.24f, 12.0f, 4.04f)
            close()
            moveTo(4.26f, 14.0f)
            curveTo(4.1f, 13.36f, 4.0f, 12.69f, 4.0f, 12.0f)
            reflectiveCurveTo(4.1f, 10.64f, 4.26f, 10.0f)
            horizontalLineTo(7.64f)
            curveTo(7.56f, 10.66f, 7.5f, 11.32f, 7.5f, 12.0f)
            reflectiveCurveTo(7.56f, 13.34f, 7.64f, 14.0f)
            horizontalLineTo(4.26f)
            close()
            moveTo(5.08f, 16.0f)
            horizontalLineTo(8.03f)
            curveTo(8.35f, 17.25f, 8.81f, 18.45f, 9.41f, 19.56f)
            curveTo(7.57f, 18.93f, 6.04f, 17.66f, 5.08f, 16.0f)
            close()
            moveTo(8.03f, 8.0f)
            horizontalLineTo(5.08f)
            curveTo(6.04f, 6.34f, 7.57f, 5.07f, 9.41f, 4.44f)
            curveTo(8.81f, 5.55f, 8.35f, 6.75f, 8.03f, 8.0f)
            close()
            moveTo(12.0f, 19.96f)
            curveTo(11.17f, 18.76f, 10.52f, 17.43f, 10.09f, 16.0f)
            horizontalLineTo(13.91f)
            curveTo(13.48f, 17.43f, 12.83f, 18.76f, 12.0f, 19.96f)
            close()
            moveTo(14.34f, 14.0f)
            horizontalLineTo(9.66f)
            curveTo(9.57f, 13.34f, 9.5f, 12.68f, 9.5f, 12.0f)
            reflectiveCurveTo(9.57f, 10.65f, 9.66f, 10.0f)
            horizontalLineTo(14.34f)
            curveTo(14.43f, 10.65f, 14.5f, 11.32f, 14.5f, 12.0f)
            reflectiveCurveTo(14.43f, 13.34f, 14.34f, 14.0f)
            close()
            moveTo(14.59f, 19.56f)
            curveTo(15.19f, 18.45f, 15.65f, 17.25f, 15.97f, 16.0f)
            horizontalLineTo(18.92f)
            curveTo(17.96f, 17.65f, 16.43f, 18.93f, 14.59f, 19.56f)
            close()
            moveTo(16.36f, 14.0f)
            curveTo(16.44f, 13.34f, 16.5f, 12.68f, 16.5f, 12.0f)
            reflectiveCurveTo(16.44f, 10.66f, 16.36f, 10.0f)
            horizontalLineTo(19.74f)
            curveTo(19.9f, 10.64f, 20.0f, 11.31f, 20.0f, 12.0f)
            reflectiveCurveTo(19.9f, 13.36f, 19.74f, 14.0f)
            horizontalLineTo(16.36f)
            close()
        }
    }

    val Remove: ImageVector by lazy {
        icon("Remove") {
            moveTo(18.0f, 13.0f)
            horizontalLineTo(6.0f)
            verticalLineTo(11.0f)
            horizontalLineTo(18.0f)
            verticalLineTo(13.0f)
            close()
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            moveTo(6.0f, 19.0f)
            horizontalLineTo(10.0f)
            verticalLineTo(5.0f)
            horizontalLineTo(6.0f)
            verticalLineTo(19.0f)
            close()
            moveTo(14.0f, 5.0f)
            verticalLineTo(19.0f)
            horizontalLineTo(18.0f)
            verticalLineTo(5.0f)
            horizontalLineTo(14.0f)
            close()
        }
    }

    val VideoLibrary: ImageVector by lazy {
        icon("VideoLibrary") {
            moveTo(4.0f, 6.0f)
            horizontalLineTo(2.0f)
            verticalLineTo(20.0f)
            curveTo(2.0f, 21.1f, 2.9f, 22.0f, 4.0f, 22.0f)
            horizontalLineTo(18.0f)
            verticalLineTo(20.0f)
            horizontalLineTo(4.0f)
            verticalLineTo(6.0f)
            close()
            moveTo(20.0f, 2.0f)
            horizontalLineTo(8.0f)
            curveTo(6.9f, 2.0f, 6.0f, 2.9f, 6.0f, 4.0f)
            verticalLineTo(16.0f)
            curveTo(6.0f, 17.1f, 6.9f, 18.0f, 8.0f, 18.0f)
            horizontalLineTo(20.0f)
            curveTo(21.1f, 18.0f, 22.0f, 17.1f, 22.0f, 16.0f)
            verticalLineTo(4.0f)
            curveTo(22.0f, 2.9f, 21.1f, 2.0f, 20.0f, 2.0f)
            close()
            moveTo(12.0f, 14.5f)
            verticalLineTo(5.5f)
            lineTo(18.0f, 10.0f)
            lineTo(12.0f, 14.5f)
            close()
        }
    }

    val Archive: ImageVector by lazy {
        icon("Archive") {
            moveTo(20.54f, 5.23f)
            lineTo(19.15f, 3.55f)
            curveTo(18.88f, 3.21f, 18.47f, 3.0f, 18.0f, 3.0f)
            horizontalLineTo(6.0f)
            curveTo(5.53f, 3.0f, 5.12f, 3.21f, 4.84f, 3.55f)
            lineTo(3.46f, 5.23f)
            curveTo(3.17f, 5.57f, 3.0f, 6.02f, 3.0f, 6.5f)
            verticalLineTo(19.0f)
            curveTo(3.0f, 20.1f, 3.9f, 21.0f, 5.0f, 21.0f)
            horizontalLineTo(19.0f)
            curveTo(20.1f, 21.0f, 21.0f, 20.1f, 21.0f, 19.0f)
            verticalLineTo(6.5f)
            curveTo(21.0f, 6.02f, 20.83f, 5.57f, 20.54f, 5.23f)
            close()
            moveTo(12.0f, 17.5f)
            lineTo(6.5f, 12.0f)
            horizontalLineTo(10.0f)
            verticalLineTo(10.0f)
            horizontalLineTo(14.0f)
            verticalLineTo(12.0f)
            horizontalLineTo(17.5f)
            lineTo(12.0f, 17.5f)
            close()
            moveTo(5.12f, 5.0f)
            lineTo(5.93f, 4.0f)
            horizontalLineTo(17.93f)
            lineTo(18.87f, 5.0f)
            horizontalLineTo(5.12f)
            close()
        }
    }

    val Description: ImageVector by lazy {
        icon("Description") {
            moveTo(14.0f, 2.0f)
            horizontalLineTo(6.0f)
            curveTo(4.9f, 2.0f, 4.01f, 2.9f, 4.01f, 4.0f)
            lineTo(4.0f, 20.0f)
            curveTo(4.0f, 21.1f, 4.89f, 22.0f, 5.99f, 22.0f)
            horizontalLineTo(18.0f)
            curveTo(19.1f, 22.0f, 20.0f, 21.1f, 20.0f, 20.0f)
            verticalLineTo(8.0f)
            lineTo(14.0f, 2.0f)
            close()
            moveTo(16.0f, 18.0f)
            horizontalLineTo(8.0f)
            verticalLineTo(16.0f)
            horizontalLineTo(16.0f)
            verticalLineTo(18.0f)
            close()
            moveTo(16.0f, 14.0f)
            horizontalLineTo(8.0f)
            verticalLineTo(12.0f)
            horizontalLineTo(16.0f)
            verticalLineTo(14.0f)
            close()
            moveTo(13.0f, 9.0f)
            verticalLineTo(3.5f)
            lineTo(18.5f, 9.0f)
            horizontalLineTo(13.0f)
            close()
        }
    }

    val OpenInNew: ImageVector by lazy {
        icon("OpenInNew") {
            moveTo(19.0f, 19.0f)
            horizontalLineTo(5.0f)
            verticalLineTo(5.0f)
            horizontalLineTo(12.0f)
            verticalLineTo(3.0f)
            horizontalLineTo(5.0f)
            curveTo(3.89f, 3.0f, 3.0f, 3.9f, 3.0f, 5.0f)
            verticalLineTo(19.0f)
            curveTo(3.0f, 20.1f, 3.89f, 21.0f, 5.0f, 21.0f)
            horizontalLineTo(19.0f)
            curveTo(20.1f, 21.0f, 21.0f, 20.1f, 21.0f, 19.0f)
            verticalLineTo(12.0f)
            horizontalLineTo(19.0f)
            verticalLineTo(19.0f)
            close()
            moveTo(14.0f, 3.0f)
            verticalLineTo(5.0f)
            horizontalLineTo(17.59f)
            lineTo(7.76f, 14.83f)
            lineTo(9.17f, 16.24f)
            lineTo(19.0f, 6.41f)
            verticalLineTo(10.0f)
            horizontalLineTo(21.0f)
            verticalLineTo(3.0f)
            horizontalLineTo(14.0f)
            close()
        }
    }

    val MusicNote: ImageVector by lazy {
        icon("MusicNote") {
            moveTo(12.0f, 3.0f)
            verticalLineTo(13.55f)
            curveTo(11.41f, 13.21f, 10.73f, 13.0f, 10.0f, 13.0f)
            curveTo(7.79f, 13.0f, 6.0f, 14.79f, 6.0f, 17.0f)
            reflectiveCurveTo(7.79f, 21.0f, 10.0f, 21.0f)
            reflectiveCurveTo(14.0f, 19.21f, 14.0f, 17.0f)
            verticalLineTo(7.0f)
            horizontalLineTo(18.0f)
            verticalLineTo(3.0f)
            horizontalLineTo(12.0f)
            close()
        }
    }

    private fun icon(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                fillAlpha = 1f,
                stroke = null,
                strokeAlpha = 1f,
                strokeLineWidth = 1f,
                strokeLineCap = StrokeCap.Butt,
                strokeLineJoin = StrokeJoin.Miter,
                strokeLineMiter = 1f,
                pathFillType = PathFillType.NonZero,
                pathBuilder = block,
            )
        }.build()
}
