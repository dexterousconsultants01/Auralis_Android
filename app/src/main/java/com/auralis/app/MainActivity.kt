package com.auralis.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat

fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

fun hasMediaPermission(ctx: Context): Boolean {
    val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Player.connect(this)
        if (hasMediaPermission(this)) Library.refresh(this)
        YTAuth.refresh()
        handleIntent(intent)
        setContent { AuralisTheme { AppRoot() } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }

    /** "Open with Auralis" from a file manager: audio plays in the player, video opens in the video screen. */
    private fun handleIntent(i: Intent?) {
        val uri = i?.data ?: return
        if (i.action != Intent.ACTION_VIEW) return
        val type = contentResolver.getType(uri) ?: ""
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Media"
        if (type.startsWith("video")) Nav.push(Dest.Video(uri.toString(), name))
        else Player.playOne(Track(fnv(uri.toString()), name.substringBeforeLast('.'), "Unknown Artist", "Unknown Album", 0.0, uri.toString()))
        i.data = null
    }
}
