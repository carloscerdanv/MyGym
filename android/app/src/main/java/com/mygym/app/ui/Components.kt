package com.mygym.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mygym.app.data.Category

private fun vector(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
        .build()

object AppIcons {
    val Bell: ImageVector by lazy {
        vector(
            "Bell",
            "M12,22c1.1,0 2,-0.9 2,-2h-4c0,1.1 0.89,2 2,2zM18,16v-5c0,-3.07 -1.64,-5.64 -4.5,-6.32V4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68C7.63,5.36 6,7.92 6,11v5l-2,2v1h16v-1l-2,-2z",
        )
    }
    val BellOff: ImageVector by lazy {
        vector(
            "BellOff",
            "M20,18.69L7.84,6.14 5.27,3.49 4,4.76l2.8,2.8v0.01c-0.52,0.99 -0.8,2.16 -0.8,3.42v5l-2,2v1h13.73l2,2L21,19.72l-1,-1.03zM12,22c1.11,0 2,-0.89 2,-2h-4c0,1.11 0.89,2 2,2zM18,14.68L18,11c0,-3.08 -1.63,-5.64 -4.5,-6.32L13.5,4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68c-0.15,0.03 -0.29,0.08 -0.42,0.12 -0.1,0.03 -0.2,0.07 -0.3,0.11h-0.01c-0.01,0 -0.01,0 -0.02,0.01 -0.23,0.09 -0.46,0.2 -0.68,0.31 0,0 -0.01,0 -0.01,0.01L18,14.68z",
        )
    }
}

private val HexShape: Shape = GenericShape { size, _ ->
    moveTo(size.width * 0.25f, 0f)
    lineTo(size.width * 0.75f, 0f)
    lineTo(size.width, size.height * 0.5f)
    lineTo(size.width * 0.75f, size.height)
    lineTo(size.width * 0.25f, size.height)
    lineTo(0f, size.height * 0.5f)
    close()
}

/** Each category has its own shape as well as colour and letter: square, circle, hexagon, leaf. */
fun categoryShape(c: Category): Shape = when (c) {
    Category.STRENGTH -> RoundedCornerShape(4.dp)
    Category.CARDIO -> RoundedCornerShape(50)
    Category.HIIT -> HexShape
    Category.ACTIVITY -> RoundedCornerShape(topStart = 9.dp, topEnd = 2.dp, bottomEnd = 9.dp, bottomStart = 2.dp)
}

@Composable
fun CatBadge(category: Category, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(categoryShape(category))
            .background(Palette.of(category)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            category.letter,
            color = Palette.OnCategory,
            fontSize = (size.value * 0.55f).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Large (44dp) selectable box used for tiles, chips and option groups. */
@Composable
fun ToggleBox(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (selected) Palette.Accent else Palette.Button)
            .border(1.dp, if (selected) Palette.Accent else Palette.Border, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (selected) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
            leading?.invoke()
            Text(
                text,
                color = Color.White,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                fontSize = 14.sp,
            )
        }
    }
}

val DialogPadding = Modifier.padding(vertical = 4.dp)

/**
 * Day tabs: all tabs share the full width when they fit (min 56dp each);
 * otherwise they keep a fixed width and the row scrolls sideways.
 */
@Composable
fun DayTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val tabMin = 56.dp
        val fits = labels.size * tabMin.value <= maxWidth.value
        val scroll = androidx.compose.foundation.rememberScrollState()
        val tabPx = with(androidx.compose.ui.platform.LocalDensity.current) { tabMin.roundToPx() }
        androidx.compose.runtime.LaunchedEffect(selected, fits) {
            if (!fits) scroll.animateScrollTo((selected * tabPx - tabPx).coerceAtLeast(0))
        }
        Column(Modifier.fillMaxWidth().wrapContentHeight()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .then(if (fits) Modifier else Modifier.horizontalScroll(scroll)),
            ) {
                labels.forEachIndexed { i, label ->
                    val sel = i == selected
                    Column(
                        (if (fits) Modifier.weight(1f) else Modifier.width(tabMin))
                            .selectable(selected = sel, role = Role.Tab, onClick = { onSelect(i) }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.height(45.dp), contentAlignment = Alignment.Center) {
                            Text(
                                label,
                                maxLines = 1,
                                softWrap = false,
                                fontSize = 14.sp,
                                color = if (sel) Palette.TextMain else Palette.TextDim,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                        Box(
                            Modifier.fillMaxWidth().height(3.dp)
                                .background(if (sel) Palette.Accent else androidx.compose.ui.graphics.Color.Transparent),
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.BorderSoft))
        }
    }
}
