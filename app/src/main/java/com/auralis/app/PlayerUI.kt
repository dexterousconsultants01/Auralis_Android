package com.auralis.app

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player as M3
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ProgressLine() {
    val p = pal()
    val f = (Player.position / maxOf(Player.duration, 1.0)).toFloat().coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(2.dp).background(p.sub.copy(alpha = .2f))) { Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(p.accent)) }
}

// ───────────── Mini player (sits above the tab bar) ─────────────
@Composable
fun MiniPlayer() {
    val p = pal(); val t = Player.current ?: return
    val scope = rememberCoroutineScope()
    val off = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp)
        .offset { IntOffset(0, off.value.roundToInt().coerceAtLeast(0)) }
        .graphicsLayer { alpha = 1f - (off.value.coerceIn(0f, 160f) / 220f) }
        .pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = { scope.launch { if (off.value > 70f) { off.animateTo(300f, tween(140)); Player.stop(); off.snapTo(0f) } else off.animateTo(0f, spring()) } },
                onDragCancel = { scope.launch { off.animateTo(0f, spring()) } },
            ) { _, d -> scope.launch { off.snapTo(off.value + d) } }
        }
        .clip(RoundedCornerShape(22.dp)).background(p.bgTop.copy(alpha = if (p.dark) .94f else .97f)).border(1.dp, p.accent.copy(alpha = .6f), RoundedCornerShape(22.dp))) {
        Row(Modifier.padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { Nav.showPlayer = true }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Art(t, Modifier.size(46.dp), RoundedCornerShape(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Player.error?.lineSequence()?.first() ?: t.artist, color = p.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (t.yt != null) {
                val liked = Favorites.contains(t)
                IconBtn(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favourite", tint = if (liked) p.accent else p.text, size = 22.dp, box = 38.dp) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); Favorites.toggle(t)
                }
            }
            IconBtn(Icons.Default.SkipPrevious, "Previous", size = 26.dp, box = 38.dp) { Player.previous() }
            Box(Modifier.size(42.dp).clip(CircleShape).border(2.dp, p.accent, CircleShape).clickable { Player.toggle() }, contentAlignment = Alignment.Center) {
                if (Player.isLoading && !Player.isPlaying) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = p.accent)
                else Icon(if (Player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (Player.isPlaying) "Pause" else "Play", tint = p.text)
            }
            IconBtn(Icons.Default.SkipNext, "Next", size = 26.dp, box = 38.dp) { Player.next() }
        }
        ProgressLine()
    }
}

// ───────────── Vinyl ─────────────
@Composable
fun Vinyl(track: Track?, spinning: Boolean, dark: Boolean, modifier: Modifier = Modifier) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(spinning) {
        if (spinning) while (true) angle.animateTo(angle.value + 360f, tween(9000, easing = LinearEasing))
    }
    Box(modifier.shadow(if (dark) 14.dp else 12.dp, CircleShape, ambientColor = if (dark) Color.White else Color.Black, spotColor = if (dark) Color.White else Color.Black)
        .graphicsLayer { rotationZ = angle.value % 360f }
        .drawBehind {
            val s = size.minDimension
            if (dark) {
                drawCircle(Brush.linearGradient(listOf(Color(.24f, .24f, .24f), Color(.07f, .07f, .07f)), Offset.Zero, Offset(s, s)))
                drawCircle(Color.White.copy(alpha = .4f), s / 2, style = Stroke(2f))
            } else drawCircle(Color.Black)
            for (i in 1 until 8) drawCircle(Color.White.copy(alpha = if (dark) .16f else .07f), s * (1 - i * .07f) / 2, style = Stroke(1.dp.toPx()))
        }, contentAlignment = Alignment.Center) {
        Art(track, Modifier.fillMaxSize(.4f), CircleShape)
        Box(Modifier.fillMaxSize(.04f).clip(CircleShape).background(Color.Black))
    }
}

// ───────────── Full player ─────────────
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayer() {
    val t = Player.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val off = remember { Animatable(0f) }
    val dark = !Settings.playerLight
    val pp = settingsPal(Settings.theme, Settings.accent)
    val ink = if (dark) Color.White else Color.Black
    var sleepMenu by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var queue by remember { mutableStateOf(false) }
    var addDialog by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val dragModifier = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onDragEnd = { scope.launch { if (off.value > 140f) Nav.showPlayer = false; off.animateTo(0f, spring()) } },
            onDragCancel = { scope.launch { off.animateTo(0f, spring()) } },
        ) { _, d -> scope.launch { off.snapTo((off.value + d).coerceAtLeast(0f)) } }
    }
    LaunchedEffect(t) { if (t == null) Nav.showPlayer = false }
    Box(Modifier.fillMaxSize().offset { IntOffset(0, off.value.roundToInt()) }.background(if (dark) pp.background else Brush.verticalGradient(listOf(Color(.88f, .87f, .85f), Color(.88f, .87f, .85f))))
        .pointerBlock()) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().then(dragModifier), verticalAlignment = Alignment.CenterVertically) {
                    IconBtn(Icons.Default.KeyboardArrowDown, "Close", tint = ink, size = 30.dp) { Nav.showPlayer = false }
                    IconBtn(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "Light / dark", tint = ink) { Settings.playerLight = !Settings.playerLight }
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconBtn(if (Player.sleepEnd == null) Icons.Default.Bedtime else Icons.Default.BedtimeOff, "Sleep timer", tint = ink) { sleepMenu = true }
                        DropdownMenu(sleepMenu, { sleepMenu = false }) {
                            listOf(5, 10, 15, 30, 45, 60).forEach { m -> DropdownMenuItem({ Text("Sleep in $m min") }, { Player.startSleep(m); sleepMenu = false }) }
                            if (Player.sleepEnd != null) DropdownMenuItem({ Text("Cancel timer") }, { Player.cancelSleep(); sleepMenu = false })
                        }
                    }
                    IconBtn(Icons.Default.QueueMusic, "Queue", tint = ink) { queue = true }
                    IconBtn(Icons.Default.Close, "Close player", tint = ink) { Nav.showPlayer = false; Player.stop() }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().then(dragModifier), contentAlignment = Alignment.Center) {
                    val s = minOf(maxWidth, maxHeight)
                    Vinyl(t, Player.isPlaying, dark, Modifier.size(s))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(t?.title ?: "", color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(Player.error ?: t?.artist ?: "", color = ink.copy(alpha = .75f), fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    if (Player.error != null && t?.yt != null) {
                        TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${t.yt}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text("Open in YouTube app", color = pp.accent) }
                    }
                }
                if (t != null) Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (t.yt != null) {
                        val liked = Favorites.contains(t)
                        IconBtn(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favourite", tint = if (liked) pp.accent else ink) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); Favorites.toggle(t) }
                    }
                    IconBtn(Icons.Default.PlaylistAdd, "Add to playlist", tint = ink) { addDialog = true }
                    if (t.yt != null) DownloadButton(t)
                    Box {
                        Text(if (Player.speed == 1f) "1×" else "%g×".format(Player.speed), color = ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(CircleShape).clickable { speedMenu = true }.padding(horizontal = 12.dp, vertical = 10.dp))
                        DropdownMenu(speedMenu, { speedMenu = false }) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s -> DropdownMenuItem({ Text(if (s == 1f) "Normal" else "%g×".format(s)) }, { Player.setSpeed(s); speedMenu = false }) }
                        }
                    }
                }
                ScrubBar(tint = if (dark) pp.accent else Color.Black, rail = ink.copy(alpha = .18f), label = ink.copy(alpha = .7f))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 90.dp, height = 60.dp).clip(CircleShape).background(ink.copy(alpha = .1f)).clickable { Player.previous() }, contentAlignment = Alignment.Center) { Icon(Icons.Default.SkipPrevious, "Previous", tint = ink, modifier = Modifier.size(30.dp)) }
                    Box(Modifier.size(84.dp).clip(CircleShape).background(if (dark) pp.gradient else Brush.linearGradient(listOf(Color.Black, Color.Black))).clickable { haptic.performHapticFeedback(HapticFeedbackType.LongPress); Player.toggle() }, contentAlignment = Alignment.Center) {
                        val fg = if (dark) Color.Black else Color.White
                        if (Player.isLoading && !Player.isPlaying) CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp, color = fg)
                        else Icon(if (Player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (Player.isPlaying) "Pause" else "Play", tint = fg, modifier = Modifier.size(40.dp))
                    }
                    Box(Modifier.size(width = 90.dp, height = 60.dp).clip(CircleShape).background(ink.copy(alpha = .1f)).clickable { Player.next() }, contentAlignment = Alignment.Center) { Icon(Icons.Default.SkipNext, "Next", tint = ink, modifier = Modifier.size(30.dp)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(40.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    IconBtn(Icons.Default.Shuffle, "Shuffle", tint = ink.copy(alpha = if (Player.shuffle) 1f else .35f)) { Player.toggleShuffle() }
                    IconBtn(if (Player.repeatMode == M3.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Repeat", tint = ink.copy(alpha = if (Player.repeatMode == M3.REPEAT_MODE_OFF) .35f else 1f)) { Player.cycleRepeat() }
                }
            }
        }
    }
    if (addDialog && t != null) AddToPlaylistDialog(t) { addDialog = false }
    if (queue) ModalBottomSheet({ queue = false }) {
        val list = Player.upNext
        val state = rememberLazyListState()
        LaunchedEffect(Unit) { val i = list.indexOfFirst { it.id == Player.current?.id }; if (i > 2) state.scrollToItem(i - 2) }
        Text("Queue · ${fmtCount(list.size)}", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        LazyColumn(state = state, modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            itemsIndexed(list, key = { i, x -> "${x.id}-$i" }) { i, x ->
                Row(Modifier.fillMaxWidth().clickable { Player.skipTo(i); queue = false }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Art(x, Modifier.size(44.dp), RoundedCornerShape(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(x.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (x.id == Player.current?.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(x.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
