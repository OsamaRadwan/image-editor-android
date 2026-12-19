package com.osama.stillframe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import androidx.core.graphics.PathParser

/** Small single-stroke icon set drawn on a common 24-unit grid. */
enum class G(val data: String) {
    IMAGE("M13 4H6Q3 4 3 7V18Q3 21 6 21H17Q20 21 20 18V11 M3 17L9 11L16 18 M14 16L17 13L20 16 M18 2V8 M15 5H21 M8 7.5h.2"),
    FOLDER("M3 18V6Q3 4 5 4H10L12 7H19Q21 7 21 9V10H6L3 18Q3 20 5 20H18Q20 20 20.5 18L22 10H20"),
    SETTINGS("M9 5L10 2H14L15 5L17 6L20 5L22 9L20 11V13L22 15L20 19L17 18L15 19L14 22H10L9 19L7 18L4 19L2 15L4 13V11L2 9L4 5L7 6Z M15.5 12a3.5 3.5 0 1 1 -7 0a3.5 3.5 0 1 1 7 0"),
    BACK("M20 12H4M11 5L4 12L11 19"), UNDO("M3 10L8 5M3 10L8 15M3 10H14Q21 10 21 17V19"),
    REDO("M21 10L16 5M21 10L16 15M21 10H10Q3 10 3 17V19"),
    EXPORT("M3 15V18Q3 21 6 21H18Q21 21 21 18V15 M12 16V3 M7 8L12 3L17 8"),
    SAVE("M3 16V18Q3 21 6 21H18Q21 21 21 18V16 M12 3V15 M7 10L12 15L17 10"),
    MORE("M12 5v.4 M12 11.8v.4 M12 18.6v.4"), PLUS("M4 12H20 M12 4V20"), MINUS("M4 12H20"),
    CLOSE("M6 6L18 18M18 6L6 18"), CHECK("M4 12L9 17L20 6"),
    FIT("M3 9V4H8 M16 4H21V9 M21 15V20H16 M8 20H3V15 M8 9H16V15H8Z"),
    COMPARE("M12 2V22 M9 5H5Q3 5 3 7V17Q3 19 5 19H9M15 5H19Q21 5 21 7V17Q21 19 19 19H15 M15 9H20 M15 13H20 M15 17H20"),
    CROP("M6 2V16Q6 18 8 18H22 M2 6H16Q18 6 18 8V22 M8.5 15.5L15.5 8.5"),
    ADJUST("M3 6H6 M10 6H21 M3 12H14 M18 12H21 M3 18H7 M11 18H21 M10 6a2 2 0 1 1 -4 0a2 2 0 1 1 4 0 M18 12a2 2 0 1 1 -4 0a2 2 0 1 1 4 0 M11 18a2 2 0 1 1 -4 0a2 2 0 1 1 4 0"),
    FILTERS("M17.5 8a5.5 5.5 0 1 1 -11 0a5.5 5.5 0 1 1 11 0 M13.5 15.5a5.5 5.5 0 1 1 -11 0a5.5 5.5 0 1 1 11 0 M21.5 15.5a5.5 5.5 0 1 1 -11 0a5.5 5.5 0 1 1 11 0"),
    TEXT("M3 8V4H21V8 M12 4V20 M8 20H16"),
    DRAW("M15 5L18 2L22 6L19 9 M15 5L19 9L8 20L2 22L4 16Z M4 16L8 20"),
    SHAPES("M12 3H3V15H9M15 8V3H12 M21 15a6 6 0 1 1 -12 0a6 6 0 1 1 12 0"),
    OBJECTS("M2 8L12 3L22 8L12 13Z M2 12L12 17L22 12 M2 16L12 21L22 16"),
    RESET("M4 4V10H10 M4 10A8.5 8.5 0 1 1 5 17"),
    ROTATE_R("M15 2L20 6L16 11 M20 6H10A7.5 7.5 0 0 0 10 21H15M16 15H21V20H16Z"),
    ROTATE_L("M9 2L4 6L8 11 M4 6H14A7.5 7.5 0 0 1 14 21H9M3 15H8V20H3Z"),
    FLIP_X("M12 2V5M12 8V11M12 14V17M12 20V22M8 5V19H2ZM16 5V19H22Z"),
    FLIP_Y("M2 12H5M8 12H11M14 12H17M20 12H22M5 8H19V2ZM5 16H19V22Z"),
    ARROW("M4 20L20 4M7 4H20V17"), RECT("M3 5H21V19H3Z"),
    ELLIPSE("M22 12a10 8 0 1 1 -20 0a10 8 0 1 1 20 0"),
    DELETE("M3 6H21M9 6V3H15V6 M6 6L7 21H17L18 6M10 10V17M14 10V17"),
    LEFT("M20 12H4M11 5L4 12L11 19"), RIGHT("M4 12H20M13 5L20 12L13 19"),
    UP("M12 20V4M5 11L12 4L19 11"), DOWN("M12 4V20M5 13L12 20L19 13"),
    SHARE("M9 11L16 7M9 13L16 17 M9 12a3 3 0 1 1 -6 0a3 3 0 1 1 6 0 M21 5a3 3 0 1 1 -6 0a3 3 0 1 1 6 0 M21 19a3 3 0 1 1 -6 0a3 3 0 1 1 6 0"),
    LOCK("M5 10H19V21H5Z M8 10V7A4 4 0 0 1 16 7V10 M12 14V17"),
    OPEN("M12 4H6Q4 4 4 6V18Q4 20 6 20H18Q20 20 20 18V12 M14 3H21V10M21 3L11 13"),
    WARNING("M12 3L22 20H2Z M12 9V13 M12 16V16.2")
}

@Composable
fun Glyph(g: G, size: Dp=23.dp, tint: Color=LocalContentColor.current) {
    val path=remember(g) { PathParser.createPathFromPathData(g.data).asComposePath() }
    val rtl=LocalLayoutDirection.current==LayoutDirection.Rtl && g==G.BACK
    Canvas(Modifier.size(size)) {
        if (rtl) translate(this.size.width) { scale(-1f,1f,Offset.Zero) { drawGlyph(g,path,tint) } }
        else drawGlyph(g,path,tint)
    }
}
private fun DrawScope.drawGlyph(g:G, path: Path,tint: Color) = scale(size.width/24,size.height/24,Offset.Zero) {
    drawPath(path,tint,style=Stroke(if (g==G.MORE) 3f else 1.8f,cap=StrokeCap.Round,join=StrokeJoin.Round))
}

@Composable
fun IconAction(g:G, label:Int, enabled:Boolean=true, active:Boolean=false, action:()->Unit) {
    val desc=stringResource(label)
    IconButton(onClick=action,enabled=enabled,modifier=Modifier.size(48.dp).semantics {
        contentDescription=desc
        if (active) selected=true
    },colors=IconButtonDefaults.iconButtonColors(
        containerColor=if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor=if (active) MaterialTheme.colorScheme.onPrimaryContainer else LocalContentColor.current)) {
        Glyph(g)
    }
}
