package com.auralis.app

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** YouTube's official embedded player. It stays visible and pauses when the app leaves the screen. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeScreen(id: String, title: String, next: String) {
    var web by remember { mutableStateOf<WebView?>(null) }
    val owner = LocalLifecycleOwner.current
    BackHandler { Nav.pop() }
    DisposableEffect(owner) {
        Player.pause()
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) web?.onPause()
            if (e == Lifecycle.Event.ON_RESUME) web?.onResume()
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).pointerBlock().systemBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Default.ArrowBack, "Back", tint = Color.White) { Nav.pop() }
            Text(title, color = Color.White, maxLines = 1)
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.material3.TextButton(onClick = {
            try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://music.youtube.com/watch?v=$id"))) }
            catch (e: android.content.ActivityNotFoundException) {}
        }) { Text("Song not playing? Open in YouTube Music") }
        key(id) {
            AndroidView(factory = { ctx ->
                WebView(ctx).apply {
                    web = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webChromeClient = android.webkit.WebChromeClient()
                    settings.mediaPlaybackRequiresUserGesture = false
                    val src = "https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&playlist=$next"
                    val html = "<body style='margin:0;background:#000'><iframe referrerpolicy='strict-origin-when-cross-origin' width='100%' height='100%' src='$src' frameborder='0' allow='autoplay; encrypted-media'></iframe></body>"
                    loadDataWithBaseURL("https://com.auralis.app", html, "text/html", "utf-8", null)
                }
            }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f), onRelease = { it.destroy() })
        }
    }
}
