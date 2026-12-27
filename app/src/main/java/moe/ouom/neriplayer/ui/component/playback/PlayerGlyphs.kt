package moe.ouom.neriplayer.ui.component.playback

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Original playback glyphs. Paths share a 24-unit SVG viewport with the desktop player. */
internal object PlayerGlyphs {
    private fun glyph(name: String, path: String, width: Float = 0f, mirror: Boolean = false) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).apply {
            val ink = SolidColor(Color.Black)
            addPath(
                pathData = addPathNodes(path),
                fill = if (width == 0f) ink else null,
                stroke = if (width > 0f) ink else null,
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }.build()

    val Play = glyph("play", "M5 4.6Q5 1.6 7.6 3.1L20.5 10.5Q23 12 20.5 13.5L7.6 20.9Q5 22.4 5 19.4Z")
    val Pause = glyph("pause", "M5 4Q5 3 6.2 3H9.2Q10.4 3 10.4 4V20Q10.4 21 9.2 21H6.2Q5 21 5 20ZM13.6 4Q13.6 3 14.8 3H17.8Q19 3 19 4V20Q19 21 17.8 21H14.8Q13.6 21 13.6 20Z")
    val Next = glyph("skip_next", "M1.3 6.4Q1.3 4.3 3.2 5.5L11.5 11V6.4Q11.5 4.3 13.4 5.5L22 11Q23.6 12 22 13L13.4 18.5Q11.5 19.7 11.5 17.6V13L3.2 18.5Q1.3 19.7 1.3 17.6Z")
    val Previous = glyph("skip_previous", "M22.7 6.4Q22.7 4.3 20.8 5.5L12.5 11V6.4Q12.5 4.3 10.6 5.5L2 11Q0.4 12 2 13L10.6 18.5Q12.5 19.7 12.5 17.6V13L20.8 18.5Q22.7 19.7 22.7 17.6Z")
    val Shuffle = glyph("shuffle", "M2.5 6.5H5C11 6.5 12 17.5 18 17.5H22M19 14.5L22 17.5 19 20.5M2.5 17.5H5Q7.3 17.5 9.4 14.7M14.1 9.1Q16 6.5 18 6.5H22M19 3.5L22 6.5 19 9.5", 2f)
    val Repeat = glyph("repeat", "M3 13V10Q3 6 7 6H20L17 3M20 6L17 9M21 11V14Q21 18 17 18H4L7 15M4 18L7 21", 2f)
    val RepeatOne = glyph("repeat_one", "M3 13V10Q3 6 7 6H20L17 3M20 6L17 9M21 11V14Q21 18 17 18H4L7 15M4 18L7 21M11 10.7L12.6 9.6V14.5", 1.9f)
    val Heart = glyph("favorite", "M12 20.8C9 18.7 2 14 2 8.8C2 3.1 8.9 1.5 12 6.4C15.1 1.5 22 3.1 22 8.8C22 14 15 18.7 12 20.8Z", 1.85f)
    val Liked = glyph("liked", "M12 21.5C8.8 19.3 1.2 14.4 1.2 8.7C1.2 2.6 8.4 0.4 12 5.3C15.6 0.4 22.8 2.6 22.8 8.7C22.8 14.4 15.2 19.3 12 21.5Z")
    val Down = glyph("keyboard_arrow_down", "M4 8.5L12 15.5 20 8.5", 2.6f)
    val Back = glyph("back", "M15.5 4L8.5 12 15.5 20", 2.6f, mirror = true)
    val More = glyph("more_vert", "M5 12h0.1M12 12h0.1M19 12h0.1", 4f)
    val Comment = glyph("comment", "M7 18H6Q2.5 18 2.5 14.5V7.5Q2.5 4 6 4H18Q21.5 4 21.5 7.5V14.5Q21.5 18 18 18H12L7 21.5ZM7 9H17M7 13H14", 1.8f)
    val Queue = glyph("queue_music", "M3 5H21M3 11H21M3 17H13M18 15L21.5 17.5 18 20Z", 2f)
    val Add = glyph("playlist_add", "M3 5H21M3 11H14M3 17H11M18.5 13V21M14.5 17H22.5", 2f)
    val Timer = glyph("timer", "M21 13A9 9 0 1 1 3 13A9 9 0 1 1 21 13M12 8V13L15 15M10 1.5H14", 1.8f)
    val Volume = glyph("volume_up", "M2 9H6L11 4.5V19.5L6 15H2ZM15 8.5Q18 12 15 15.5M18.5 5Q24.5 12 18.5 19", 1.9f)
    val Mute = glyph("mute", "M2 9H6L11 4.5V19.5L6 15H2ZM15.5 9L21.5 15M15.5 15L21.5 9", 1.9f)
    val Effects = glyph("tune", "M2 10V14M7 6V18M12 2.5V21.5M17 7.5V16.5M22 10V14", 2.2f)
    val Mic = glyph("mic", "M8 6A4 4 0 1 1 16 6V11A4 4 0 1 1 8 11ZM4 10A8 8 0 0 0 20 10M12 18V22", 1.9f)
    val Lyrics = glyph("lyrics", "M6 18Q3 18 3 15V6Q3 3 6 3H18Q21 3 21 6V15Q21 18 18 18H12L7 22V18ZM8 9H10V11L8 13M14 9H16V11L14 13", 1.8f)
    val Speed = glyph("speed", "M4 18A10 10 0 1 1 20 18ZM12 14L17 8M6 12H7M12 6V7", 2f)
    val Share = glyph("share", "M12 14V2L8 6M12 2L16 6M7 10H4V21H20V10H17", 1.9f)
    val Headphones = glyph("headphones", "M3 16V11A9 9 0 0 1 21 11V16M3 16Q3 12 7 12H8V21H7Q3 21 3 16ZM21 16Q21 12 17 12H16V21H17Q21 21 21 16Z", 1.9f)
    val Output = glyph("output", "M6 17H4Q2 17 2 15V6Q2 4 4 4H20Q22 4 22 6V15Q22 17 20 17H18M7 21L12 14L17 21Z", 1.8f)
    val Room = glyph("room", "M4 16A10 10 0 1 1 20 16M7.5 13.5A6 6 0 1 1 16.5 13.5M12 10L8 21H16Z", 1.9f)
    val Pulse = glyph("pulse", "M12 21C9 19 2 14 2 8.8C2 3.1 8.9 1.5 12 6.4C15.1 1.5 22 3.1 22 8.8C22 14 15 19 12 21ZM5 11.5H9L11 8L13 15L15 11.5H19", 1.8f)
}
