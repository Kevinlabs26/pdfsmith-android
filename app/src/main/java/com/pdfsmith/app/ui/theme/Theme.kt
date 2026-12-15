package com.pdfsmith.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * 配色取「图纸 + 墨」的意象：冷白纸底、深靛墨字、一个克制的蓝作强调。
 * 工具类 App 最怕花，所以只有 primary 一处高饱和色，其余全部是中性灰阶。
 */
private val Ink900 = Color(0xFF14161A)
private val Ink700 = Color(0xFF3D434D)
private val Ink500 = Color(0xFF6B7280)
private val Ink300 = Color(0xFF9CA3AF)
private val Paper0 = Color(0xFFFFFFFF)
private val Paper50 = Color(0xFFF7F8FA)
private val Paper100 = Color(0xFFEFF1F5)
private val Paper200 = Color(0xFFE3E7ED)

private val Blue600 = Color(0xFF2557D6)
private val Blue500 = Color(0xFF3B6FE8)
private val Blue100 = Color(0xFFE3EBFC)
private val Blue900 = Color(0xFF0B2E7A)

/** 每个工具一个色相，让九宫格有辨识度但不刺眼 */
object ToolAccent {
    val Blue = Color(0xFF2557D6)
    val Violet = Color(0xFF6D46D9)
    val Teal = Color(0xFF0E8A7D)
    val Amber = Color(0xFFB4720A)
    val Rose = Color(0xFFB8325A)
    val Slate = Color(0xFF475569)
}

private val LightScheme = lightColorScheme(
    primary = Blue600,
    onPrimary = Color.White,
    primaryContainer = Blue100,
    onPrimaryContainer = Blue900,

    secondary = Ink700,
    onSecondary = Color.White,
    secondaryContainer = Paper100,
    onSecondaryContainer = Ink900,

    tertiary = ToolAccent.Teal,
    onTertiary = Color.White,

    background = Paper50,
    onBackground = Ink900,
    surface = Paper0,
    onSurface = Ink900,
    surfaceVariant = Paper100,
    onSurfaceVariant = Ink500,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Paper50,
    surfaceContainer = Paper100,
    surfaceContainerHigh = Paper200,

    outline = Ink300,
    outlineVariant = Paper200,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF9DBAFF),
    onPrimary = Color(0xFF00285E),
    primaryContainer = Color(0xFF16386E),
    onPrimaryContainer = Color(0xFFD8E3FF),

    secondary = Color(0xFFC3C8D2),
    onSecondary = Color(0xFF2A2F38),
    secondaryContainer = Color(0xFF2A2F38),
    onSecondaryContainer = Color(0xFFE4E6EB),

    tertiary = Color(0xFF5FD3C4),
    onTertiary = Color(0xFF003731),

    background = Color(0xFF101216),
    onBackground = Color(0xFFE8EAEE),
    surface = Color(0xFF171A1F),
    onSurface = Color(0xFFE8EAEE),
    surfaceVariant = Color(0xFF22262D),
    onSurfaceVariant = Color(0xFF9BA3AE),
    surfaceContainerLowest = Color(0xFF0C0E11),
    surfaceContainerLow = Color(0xFF14171B),
    surfaceContainer = Color(0xFF1B1F25),
    surfaceContainerHigh = Color(0xFF23272E),

    outline = Color(0xFF5A616B),
    outlineVariant = Color(0xFF2E333B),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)

/**
 * 字体：默认系统字体，但把字重和字间距调紧一点。
 * Material 默认的 headline 字距偏松，用在工具 App 上显得松散。
 */
private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.1).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.15.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.4.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp
    )
)

@Composable
fun PdfSmithTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) DarkScheme else LightScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = AppTypography,
        content = content
    )
}

/** 统一圆角尺度 */
object Radii {
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 28.dp
}

/** 统一间距尺度（4 的倍数） */
object Space {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
}
