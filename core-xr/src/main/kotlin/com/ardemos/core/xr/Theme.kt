package com.ardemos.core.xr

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The shared look of the suite. Phones get a deep-space dark theme with one accent colour per
 * app. Optical see-through glasses (XREAL Aura) render black as transparent, so the XR variant
 * uses light translucent surfaces and dark text for contrast against the real world.
 */
data class SuitePalette(
    val accent: Color,
    val accent2: Color,
    val glass: Color,
    val glassBorder: Color,
    val onGlass: Color,
    val onGlassMuted: Color,
    val danger: Color = Color(0xFFFF5C7A),
    val warning: Color = Color(0xFFFFC25C),
    val success: Color = Color(0xFF4CE0A0),
    val isOpticalSeeThrough: Boolean,
)

val LocalSuitePalette = staticCompositionLocalOf {
    SuitePalette(Color(0xFF7CF7FF), Color(0xFFB18CFF), Color(0xCC121826), Color(0x33FFFFFF), Color.White, Color(0xB3FFFFFF), isOpticalSeeThrough = false)
}

object Suite {
    val palette: SuitePalette @Composable get() = LocalSuitePalette.current
}

private val SuiteTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Black, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.6.sp),
)

/**
 * Wrap every screen in this. [opticalSeeThrough] defaults to "is this an Android XR device", so on
 * the Aura every screen (Home Space and Full Space) uses the light translucent style.
 */
@Composable
fun SuiteTheme(
    accent: Color,
    accent2: Color = accent.copy(alpha = 1f).let { Color(0xFFB18CFF) },
    opticalSeeThrough: Boolean = isSpatial() || androidx.xr.compose.platform.LocalSpatialConfiguration.current.hasXrSpatialFeature,
    content: @Composable () -> Unit,
) {
    val palette = if (opticalSeeThrough) SuitePalette(
        accent = accent, accent2 = accent2,
        glass = Color(0xE6F4F7FF), glassBorder = Color(0x66FFFFFF),
        onGlass = Color(0xFF0E1424), onGlassMuted = Color(0xFF46506A),
        isOpticalSeeThrough = true,
    ) else SuitePalette(
        accent = accent, accent2 = accent2,
        glass = Color(0xD9121826), glassBorder = Color(0x26FFFFFF),
        onGlass = Color.White, onGlassMuted = Color(0xB3E6ECFF),
        isOpticalSeeThrough = false,
    )
    val scheme: ColorScheme = if (opticalSeeThrough) lightColorScheme(
        primary = accent, secondary = accent2, background = Color(0xFFF4F7FF), surface = palette.glass,
        onSurface = palette.onGlass, onBackground = palette.onGlass, onPrimary = Color(0xFF0E1424),
    ) else darkColorScheme(
        primary = accent, secondary = accent2, background = Color(0xFF0B0F17), surface = Color(0xFF121826),
        surfaceVariant = Color(0xFF1B2333), onSurface = Color.White, onBackground = Color.White,
        onPrimary = Color(0xFF0B0F17), outline = Color(0x33FFFFFF),
    )
    CompositionLocalProvider(LocalSuitePalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = SuiteTypography, content = content)
    }
}

/* ------------------------------------------------------------------------------------------- */
/* Building blocks used by every app so the suite looks like one product.                       */
/* ------------------------------------------------------------------------------------------- */

/** Frosted card. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 22.dp,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = Suite.palette
    Column(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(p.glass)
            .border(BorderStroke(1.dp, p.glassBorder), RoundedCornerShape(corner))
            .padding(padding),
        content = content,
    )
}

/** Primary call to action: gradient pill. */
@Composable
fun GlowButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val p = Suite.palette
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(p.accent, p.accent2)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = Color(0xFF0B0F17), modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = Color(0xFF0B0F17), style = MaterialTheme.typography.labelLarge)
    }
}

/** Secondary pill. [selected] fills it with the accent. */
@Composable
fun Chip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: ImageVector? = null,
    tint: Color? = null,
) {
    val p = Suite.palette
    val bg = if (selected) (tint ?: p.accent) else p.glass
    val fg = if (selected) Color(0xFF0B0F17) else p.onGlass
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, if (selected) Color.Transparent else p.glassBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

/** Round icon button on glass. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
) {
    val p = Suite.palette
    Box(
        modifier
            .size(46.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(if (active) p.accent else p.glass)
            .border(1.dp, p.glassBorder, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = if (active) Color(0xFF0B0F17) else p.onGlass, modifier = Modifier.size(22.dp))
    }
}

/** Small capsule label, e.g. "RISKY 34%". */
@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = true) {
    Text(
        text,
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) color else color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = if (filled) 0f else 0.6f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = if (filled) Color(0xFF0B0F17) else color,
        style = MaterialTheme.typography.labelMedium,
    )
}

/** One-line onboarding hint with a pulsing dot. Animates when [text] changes. */
@Composable
fun CoachMark(text: String?, modifier: Modifier = Modifier) {
    AnimatedContent(targetState = text, modifier = modifier, label = "coach") { t ->
        if (t != null) {
            val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
                0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a",
            )
            val p = Suite.palette
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(p.glass).border(1.dp, p.glassBorder, RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).alpha(pulse).clip(CircleShape).background(p.accent))
                Spacer(Modifier.width(10.dp))
                Text(t, color = p.onGlass, style = MaterialTheme.typography.bodyMedium)
            }
        } else Spacer(Modifier.height(1.dp))
    }
}

/** Coach line for a [StageStatus], shared across the AR demos. */
fun coachLine(status: StageStatus, mode: DemoMode, placeHint: String = "Tap a surface to place"): String? = when {
    mode == DemoMode.XR -> when (status) {
        StageStatus.UNAVAILABLE -> "Spatial session unavailable — try Preview"
        StageStatus.PLACED -> null
        else -> "Pinch and drag the glowing pad onto a table"
    }
    mode == DemoMode.PREVIEW -> null
    else -> when (status) {
        StageStatus.STARTING, StageStatus.SCANNING -> "Move your phone slowly to find a surface"
        StageStatus.READY_TO_PLACE -> placeHint
        StageStatus.TRACKING_LOST -> "Tracking lost — point back at the area"
        StageStatus.UNAVAILABLE -> "AR unavailable on this device — switched to Preview"
        StageStatus.PLACED -> null
    }
}

/** AR / Preview / Spatial switcher. Hidden when only one mode exists. */
@Composable
fun ModeSwitcher(state: DemoModeState, modifier: Modifier = Modifier) {
    if (state.available.size < 2) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (m in listOf(DemoMode.XR, DemoMode.AR, DemoMode.PREVIEW)) {
            if (m in state.available) Chip(m.label, onClick = { state.select(m) }, selected = state.mode == m)
        }
    }
}

/** Full-screen gradient backdrop for 2D screens (home, menus). */
@Composable
fun Backdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val p = Suite.palette
    Box(
        modifier
            .fillMaxSize()
            .background(
                if (p.isOpticalSeeThrough) Brush.verticalGradient(listOf(Color(0x00000000), Color(0x00000000)))
                else Brush.radialGradient(listOf(p.accent.copy(alpha = 0.18f), Color(0xFF0B0F17)), radius = 1400f),
            ),
        content = content,
    )
}

/** Section title used in panels. */
@Composable
fun PanelTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    val p = Suite.palette
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.onGlass, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) Text(subtitle, color = p.onGlassMuted, style = MaterialTheme.typography.bodyMedium)
        }
        trailing()
    }
}

/** Surface helper so app code can use MaterialTheme surfaces with the palette. */
@Composable
fun GlassSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier, color = Suite.palette.glass, contentColor = Suite.palette.onGlass, shape = RoundedCornerShape(22.dp), content = content)
}
