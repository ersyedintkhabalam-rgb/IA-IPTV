package com.iatechnology.offlinetv

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL

data class TvChannel(val name: String, val url: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { OfflineTvScreen() } }
    }
}

@Composable
private fun OfflineTvScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var online by remember { mutableStateOf(hasInternet(context)) }
    var playlistUrl by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Live TV ke liye apni licensed M3U playlist ka URL daalein.") }
    var channels by remember { mutableStateOf(emptyList<TvChannel>()) }
    var selectedTitle by remember { mutableStateOf("Koi video select nahi hua") }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    val player = remember { ExoPlayer.Builder(context).build() }

    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = hasInternet(context) }
            override fun onLost(network: Network) { online = hasInternet(context) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { online = hasInternet(context) }
        }
        cm.registerDefaultNetworkCallback(callback)
        onDispose { cm.unregisterNetworkCallback(callback); player.release() }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            selectedUri = uri
            selectedTitle = uri.lastPathSegment ?: "Offline video"
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = true
            message = "Offline video play ho raha hai."
        }
    }

    fun playChannel(channel: TvChannel) {
        selectedUri = null
        selectedTitle = channel.name
        player.setMediaItem(MediaItem.fromUri(channel.url))
        player.prepare()
        player.playWhenReady = true
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF080B24))
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(listOf(Color(0xFF080B24), Color(0xFF17104A), Color(0xFF071D3D))))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("👑  IA TECHNOLOGY PRESENTS", color = Color(0xFFFFD34E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("IA TV", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Black)
                    Text("WATCH  •  ENJOY  •  ANYTIME", color = Color(0xFFE5E9FF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("Your Ultimate Entertainment Partner", color = Color(0xFFFFD34E), fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("LIVE TV", "MOVIES", "SPORTS", "OFFLINE").forEach { item ->
                            Surface(color = Color(0x3329D9FF), shape = RoundedCornerShape(20.dp)) {
                                Text(item, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                            }
                        }
                    }
                }
            }
            Text(if (online) "Internet: Connected • Live TV available" else "Internet: Offline • Downloaded videos only",
                color = if (online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            Text("Now playing: $selectedTitle", style = MaterialTheme.typography.titleMedium)
            AndroidView(
                factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
                update = { it.player = player },
                modifier = Modifier.fillMaxWidth().height(220.dp)
            )
            Button(onClick = { videoPicker.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text("Phone se offline video select karein")
            }
            HorizontalDivider()
            Text("Live TV playlist", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = playlistUrl, onValueChange = { playlistUrl = it },
                label = { Text("Licensed M3U playlist URL") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                enabled = online && playlistUrl.startsWith("https://"),
                onClick = {
                    scope.launch {
                        message = "Playlist load ho rahi hai..."
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                URL(playlistUrl).openConnection().apply {
                                    connectTimeout = 12000
                                    readTimeout = 15000
                                    setRequestProperty("User-Agent", "IAOfflineTV/1.0")
                                }.getInputStream().bufferedReader().use { it.readText() }
                            }
                        }
                        result.onSuccess { text ->
                            val parsed = parseM3u(text)
                            channels = parsed
                            message = if (parsed.isEmpty()) "Playlist mein playable channel entries nahi mili." else "${parsed.size} channels load hue."
                        }.onFailure { message = "Playlist load nahi hui: ${it.message}" }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Load Live Channels") }
            Text(message, style = MaterialTheme.typography.bodySmall)
            Text("Channels (${channels.size})", style = MaterialTheme.typography.titleMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(channels) { channel ->
                    OutlinedButton(onClick = { playChannel(channel) }, modifier = Modifier.fillMaxWidth()) {
                        Text(channel.name)
                    }
                }
            }
        }
    }
}

private fun parseM3u(content: String): List<TvChannel> {
    val result = mutableListOf<TvChannel>()
    var name = "Live channel"
    content.lineSequence().map { it.trim() }.forEach { line ->
        when {
            line.startsWith("#EXTINF", ignoreCase = true) -> name = line.substringAfterLast(",").ifBlank { "Live channel" }
            line.isNotBlank() && !line.startsWith("#") && (line.startsWith("https://") || line.startsWith("http://")) -> {
                result += TvChannel(name, line)
                name = "Live channel"
            }
        }
    }
    return result
}

private fun hasInternet(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
