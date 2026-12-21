package diary

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private val paths = mapOf(
    "Food" to "M3.5 1v5a3 3 0 0 0 6 0V1M6.5 1v18M16.5 19V1Q13 3 13 11h3.5",
    "Travel" to "M3 15V4Q3 2 5 2H15Q17 2 17 4V15ZM3 9H17M6 15V18M14 15V18",
    "Shopping" to "M3 6h14l-1 13H4ZM7 6a3 3 0 0 1 6 0",
    "Bills" to "M4 1h12v18l-3-2-3 2-3-2-3 2ZM7 6h6M7 10h6",
    "Recharge" to "M11 1 3 12h6l-1 7 8-11h-6Z",
    "Health" to "M3 10h14M10 3v14",
    "Education" to "M0 7 10 2 20 7 10 12ZM4 9v5q6 5 12 0V9",
    "Other" to "M3 10h.01M10 10h.01M17 10h.01",
    "Back" to "M17 10H3m6-6-6 6 6 6",
    "Prev" to "M12 5l-5 5 5 5",
    "Next" to "M8 5l5 5-5 5",
    "Delete" to "M1 10 7 4h13v12H7ZM8 4l12 12M8 16 20 4",
)
@Composable fun Glyph(name: String, color: Color) {
    val path = remember(name) { PathParser().parsePathString(paths.getValue(name)).toPath() }
    val delete = name == "Delete"
    Canvas(Modifier.size(if (delete) 24.dp else 18.dp)) {
        scale(size.width / 20f, pivot=androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path,color,style=Stroke(if (delete) 1.25f else 1.55f,cap=StrokeCap.Round,
                join=if (delete) StrokeJoin.Miter else StrokeJoin.Round))
        }
    }
}
