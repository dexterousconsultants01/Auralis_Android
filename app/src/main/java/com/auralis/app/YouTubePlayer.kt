package com.auralis.app

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

data class YtState(val playing: Boolean, val id: String, val title: String, val author: String, val time: Double, val length: Double)

class YtBridge(val onState: (YtState) -> Unit) {
    @JavascriptInterface
    fun update(playing: Boolean, id: String, title: String, author: String, time: Double, length: Double) =
        onState(YtState(playing, id, title, author, time, length))
}

/** Online player: spinning CD and controls, driving YouTube's embedded player (kept visible below). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeScreen(id: String, title: String, next: String) {
    var web by remember { mutableStateOf<WebView?>(null) }
    var state by remember(id) { mutableStateOf(YtState(false, id, title, "", 0.0, 0.0)) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    val owner = LocalLifecycleOwner.current
    fun js(code: String) { web?.evaluateJavascript(code, null) }
    BackHandler { Nav.pop() }
    DisposableEffect(owner) {
        Player.pause()
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) { js("p.pauseVideo()"); web?.onPause() }
            if (e == Lifecycle.Event.ON_RESUME) web?.onResume()
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    val track = remember(state.id) {
        Track.online(Hit(state.id, state.title, state.author, state.length, "https://i.ytimg.com/vi/${state.id}/hqdefault.jpg"))
    }
    Column(Modifier.fillMaxSize().background(Color.Black).pointerBlock().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Default.ArrowBack, "Back", tint = Color.White) { Nav.pop() }
            Text("Now playing", color = Color.White)
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            Vinyl(track, state.playing, true, Modifier.aspectRatio(1f))
        }
        Text(state.title, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp))
        Text(state.author, color = Color.Gray, fontSize = 13.sp, maxLines = 1)
        Slider(scrub ?: state.time.toFloat(), { scrub = it }, valueRange = 0f..maxOf(state.length, 1.0).toFloat(),
            onValueChangeFinished = { scrub?.let { js("p.seekTo($it,true)") }; scrub = null }, modifier = Modifier.padding(horizontal = 20.dp))
        Text("${fmtTime(state.time)} / ${fmtTime(state.length)}", color = Color.Gray, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            IconBtn(Icons.Default.SkipPrevious, "Previous", tint = Color.White) { js("p.previousVideo()") }
            IconBtn(if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play or pause", tint = Color.White) {
                js(if (state.playing) "p.pauseVideo()" else "p.playVideo()")
            }
            IconBtn(Icons.Default.SkipNext, "Next", tint = Color.White) { js("p.nextVideo()") }
        }
        key(id) {
            AndroidView(factory = { ctx ->
                WebView(ctx).apply {
                    web = this
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webChromeClient = WebChromeClient()
                    addJavascriptInterface(YtBridge { state = it }, "app")
                    val ids = (listOf(id) + next.split(",").filter { it.isNotBlank() && it != id }).joinToString(",") { "'$it'" }
                    val html = """<html><head><style>html,body,#p{margin:0;width:100%;height:100%;background:#000}</style></head><body><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script><script>
var p;function onYouTubeIframeAPIReady(){p=new YT.Player('p',{width:'100%',height:'100%',playerVars:{playsinline:1,origin:'https://com.auralis.app'},
events:{onReady:function(){p.loadPlaylist([$ids]);setInterval(send,500)},onStateChange:send}})}
function send(){var d=p.getVideoData();app.update(p.getPlayerState()==1,d.video_id||'$id',d.title||'',d.author||'',p.getCurrentTime()||0,p.getDuration()||0)}
</script></body></html>"""
                    loadDataWithBaseURL("https://com.auralis.app", html, "text/html", "utf-8", null)
                }
            }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f), onRelease = { it.destroy() })
        }
    }
}
