package com.auralis.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.exp
import kotlin.math.pow

// ── Palette (same 14 looks as the iOS app: 0 System, 1 Light, 2 Dark, 3 Purple, 4 Blue, 5 Green, 6 Sunset, 7 Rose, 8 Midnight, 9 AMOLED, 10 Ocean, 11 Gold, 12 Aurora, 13 Crimson)
@Immutable
data class Palette(
    val bgTop: Color, val bgBottom: Color, val accent: Color, val accent2: Color, val text: Color, val sub: Color,
    val surface: Color, val tile: Color, val glow: Boolean, val dark: Boolean,
) {
    val gradient get() = Brush.horizontalGradient(listOf(accent, accent2))
    val background get() = Brush.verticalGradient(listOf(bgTop, bgBottom))
}

private fun c(r: Double, g: Double, b: Double, a: Double = 1.0) = Color(r.toFloat(), g.toFloat(), b.toFloat(), a.toFloat())
private val W = Color.White
private fun dk(top: Color, bot: Color, acc: Color, acc2: Color, tile: Color, glow: Boolean = true, surface: Color = W.copy(alpha = .07f)) =
    Palette(top, bot, acc, acc2, W, W.copy(alpha = .55f), surface, tile, glow, true)

object Palettes {
    val dark = dk(c(.08, .08, .10), Color.Black, c(.25, .85, .90), c(.38, .55, 1.0), c(.09, .19, .24), glow = false)
    val light = Palette(c(.97, .98, 1.0), c(.90, .93, .97), c(0.0, .58, .70), c(.25, .40, .95), c(.05, .08, .14), Color.Black.copy(alpha = .5f),
        Color.Black.copy(alpha = .06f), c(.09, .19, .24), false, false)
    val purple = dk(c(.16, .03, .30), c(.02, 0.0, .06), c(.66, .30, 1.0), c(.42, .36, 1.0), c(.10, .10, .25), surface = c(.55, .25, 1.0, .14))
    val blue = dk(c(0.0, .10, .20), c(0.0, .02, .06), c(.10, .82, .95), c(.32, .40, 1.0), c(.05, .22, .28))
    val green = dk(c(0.0, .16, .10), c(0.0, .04, .02), c(.25, .95, .55), c(.10, .75, .80), c(.04, .22, .16))
    val sunset = dk(c(.24, .07, .04), c(.06, .01, .02), c(1.0, .55, .20), c(1.0, .30, .40), c(.28, .10, .08))
    val rose = dk(c(.26, .03, .16), c(.07, 0.0, .04), c(1.0, .35, .65), c(.75, .35, 1.0), c(.25, .07, .20))
    val midnight = dk(c(.02, .04, .14), c(0.0, 0.0, .03), c(.55, .65, 1.0), c(.35, .45, .95), c(.06, .09, .26))
    val amoled = dk(Color.Black, Color.Black, c(.10, .82, .95), c(.32, .40, 1.0), c(.07, .10, .13), glow = false, surface = W.copy(alpha = .08f))
    val ocean = dk(c(0.0, .14, .22), c(0.0, .04, .10), c(.15, .85, .80), c(.20, .55, .95), c(.03, .20, .27))
    val gold = dk(c(.11, .08, .03), c(.02, .015, 0.0), c(1.0, .78, .25), c(.95, .55, .15), c(.19, .14, .05))
    val aurora = dk(c(.03, .12, .18), c(.04, .02, .12), c(.30, .95, .70), c(.60, .40, 1.0), c(.08, .16, .25))
    val crimson = dk(c(.20, 0.0, .05), c(.04, 0.0, .01), c(1.0, .25, .30), c(1.0, .50, .35), c(.24, .05, .09))

    fun preset(theme: Int, systemDark: Boolean = true): Palette = when (theme) {
        9 -> amoled; 10 -> ocean; 11 -> gold; 12 -> aurora; 13 -> crimson; 3 -> purple; 4 -> blue; 5 -> green; 6 -> sunset; 7 -> rose; 8 -> midnight
        else -> if (theme == 1 || (theme == 0 && !systemDark)) light else dark
    }
    fun make(theme: Int, systemDark: Boolean, accentHex: String): Palette {
        val p = preset(theme, systemDark)
        val v = if (accentHex.length == 6) accentHex.toLongOrNull(16) else null
        if (v == null) return p
        val r = ((v shr 16) and 255) / 255f; val g = ((v shr 8) and 255) / 255f; val b = (v and 255) / 255f
        return p.copy(accent = Color(r, g, b), accent2 = Color(minOf(1f, r * .8f + .15f), minOf(1f, g * .8f + .15f), minOf(1f, b * .8f + .25f)))
    }
}

val LocalPal = staticCompositionLocalOf { Palettes.dark }
@Composable fun pal(): Palette = LocalPal.current
/** Settings and the full player are always dark so their text can always be white (like the iOS app). */
fun settingsPal(theme: Int, accent: String) = if (theme >= 3) Palettes.make(theme, true, accent) else Palettes.dark.let { Palettes.make(2, true, accent) }

@Composable
fun AuralisTheme(content: @Composable () -> Unit) {
    val sys = androidx.compose.foundation.isSystemInDarkTheme()
    val p = remember(Settings.theme, sys, Settings.accent) { Palettes.make(Settings.theme, sys, Settings.accent) }
    val scheme = if (p.dark) darkColorScheme(primary = p.accent, onPrimary = Color.Black, background = p.bgBottom, surface = p.bgTop, onSurface = p.text, onBackground = p.text,
        secondary = p.accent2, surfaceVariant = p.tile, onSurfaceVariant = p.sub)
    else lightColorScheme(primary = p.accent, onPrimary = Color.White, background = p.bgBottom, surface = p.bgTop, onSurface = p.text, onBackground = p.text, secondary = p.accent2)
    CompositionLocalProvider(LocalPal provides p) { MaterialTheme(colorScheme = scheme, content = content) }
}

// ── Logo ──
@Composable
fun AuralisMark(size: Dp = 52.dp, p: Palette = pal()) {
    Box(Modifier.size(size).drawBehind {
        val s = this.size.minDimension; val r = s * .26f
        drawRoundRect(p.tile, cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
        drawRoundRect(W.copy(alpha = .1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r), style = Stroke(1.5f))
        fun g(x: Double, cc: Double, w: Double) = exp(-((x - cc) / w).pow(2))
        val pad = s * .2f; val w = s - pad * 2; val h = s - pad * 2 - s * .06f
        val path = Path()
        for (i in 0..80) {
            val x = i / 80.0
            val y = .62 - .14 * g(x, .28, .08) + .10 * g(x, .42, .06) - .40 * g(x, .64, .10)
            val px = pad + (x * w).toFloat(); val py = pad + (y * h).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, Brush.horizontalGradient(listOf(p.accent, p.accent2), startX = pad, endX = pad + w), style = Stroke(s * .07f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawRoundRect(p.accent.copy(alpha = .6f), topLeft = Offset(s * .25f, s * .74f), size = Size(s * .5f, s * .025f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s))
    })
}

/** Logo + AURALIS + tagline (+ optional trailing button). Same on Music, Videos, Online, Settings. */
@Composable
fun TopBar(modifier: Modifier = Modifier, onLogoTap: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    val p = pal()
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(if (onLogoTap != null) Modifier.clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onLogoTap() } else Modifier) { AuralisMark(56.dp) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("AURALIS", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, maxLines = 1)
            Text("EVERY SOUND.\nEVERY MOMENT.", color = p.accent, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp, lineHeight = 12.sp)
        }
        trailing()
    }
}

/** Gradient background with a soft accent glow (a cheap radial gradient, not a blur, so it never costs frame time). */
@Composable
fun ScreenBox(modifier: Modifier = Modifier, p: Palette = pal(), content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(p.background).drawBehind {
        if (p.glow) drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = .28f), Color.Transparent), center = Offset(size.width * .95f, 0f), radius = size.width * .8f), radius = size.width * .8f, center = Offset(size.width * .95f, 0f))
    }, content = content)
}

@Composable
fun SearchField(value: String, onValue: (String) -> Unit, prompt: String, modifier: Modifier = Modifier, onSearch: () -> Unit = {}) {
    val p = pal()
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp).height(50.dp).clip(CircleShape).background(p.surface)
        .border(1.dp, if (p.glow) p.accent.copy(alpha = .45f) else p.sub.copy(alpha = .25f), CircleShape).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Default.Search, null, tint = p.text, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(prompt, color = p.sub, fontSize = 16.sp, maxLines = 1)
            BasicTextField(value, onValue, singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = p.text, fontSize = 16.sp),
                cursorBrush = SolidColor(p.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }), modifier = Modifier.fillMaxWidth())
        }
        if (value.isNotEmpty()) Icon(Icons.Default.Close, "Clear", tint = p.sub, modifier = Modifier.size(20.dp).clip(CircleShape).clickable { onValue("") })
    }
}

// ── Artwork ──
@Composable
fun Art(url: String?, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(10.dp)) {
    Box(modifier.clip(shape).background(Color.Gray.copy(alpha = .25f))) {
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    }
}
@Composable fun Art(t: Track?, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(10.dp)) = Art(t?.art, modifier, shape)

// ── Seek bar: tap anywhere to jump, drag to scrub, no jumping back on release ──
@Composable
fun ScrubBar(tint: Color, rail: Color, label: Color, modifier: Modifier = Modifier) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var width by remember { mutableIntStateOf(1) }
    val dur = maxOf(Player.duration, 1.0)
    val frac = drag ?: (Player.position / dur).toFloat().coerceIn(0f, 1f)
    val knob by animateDpAsState(if (drag == null) 7.dp else 11.dp, spring(stiffness = Spring.StiffnessMedium), label = "knob")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(32.dp).onSizeChanged { width = maxOf(it.width, 1) }
            .pointerInput(Unit) { detectTapGestures { o -> if (Player.duration > 0) Player.seek(o.x / width * Player.duration) } }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { o -> drag = (o.x / width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let { if (Player.duration > 0) Player.seek(it * Player.duration) }; drag = null },
                    onDragCancel = { drag = null },
                ) { change, _ -> change.consume(); drag = (change.position.x / width).coerceIn(0f, 1f) }
            }.drawBehind {
                val cy = size.height / 2; val x = size.width * frac
                drawLine(rail, Offset(0f, cy), Offset(size.width, cy), 5.dp.toPx(), StrokeCap.Round)
                drawLine(tint, Offset(0f, cy), Offset(x, cy), 5.dp.toPx(), StrokeCap.Round)
                drawCircle(tint, knob.toPx(), Offset(x, cy))
            })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmtTime(frac * dur), color = label, fontSize = 12.sp)
            Text("-" + fmtTime(dur - frac * dur), color = label, fontSize = 12.sp)
        }
    }
}

@Composable
fun SectionHeader(title: String, onSeeAll: (() -> Unit)? = null) {
    val p = pal()
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = p.text, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onSeeAll != null) Text("See All", color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(CircleShape).clickable { onSeeAll() }.padding(8.dp))
    }
}
