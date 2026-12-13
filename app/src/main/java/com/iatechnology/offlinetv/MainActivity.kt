package com.iatechnology.offlinetv

import android.content.Context
import android.content.Intent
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
data class EntertainmentItem(val title: String, val search: String, val detail: String)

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
    var selectedCategory by remember { mutableStateOf("Movies") }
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
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            selectedTitle = uri.lastPathSegment ?: "Offline video"
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = true
            message = "Offline video play ho raha hai."
        }
    }

    fun playChannel(channel: TvChannel) {
        selectedTitle = channel.name
        player.setMediaItem(MediaItem.fromUri(channel.url))
        player.prepare()
        player.playWhenReady = true
    }

    val catalogue = when (selectedCategory) {
        "Movies" -> listOf(
            EntertainmentItem("Hindi full movies", "Hindi full movie official free", "YouTube par official free films khojein"),
            EntertainmentItem("South Indian movies", "South Indian full movie official Hindi dubbed", "Official movie channels ke results"),
            EntertainmentItem("Classic movies", "Public domain classic movies full movie", "Public-domain aur authorized uploads")
        )
        "Web Series" -> listOf(
            EntertainmentItem("Hindi web series", "Hindi web series full episodes official", "Official channels par available episodes"),
            EntertainmentItem("Comedy series", "Indian comedy web series official full episodes", "Free official comedy episodes"),
            EntertainmentItem("Drama series", "Indian drama web series official full episodes", "Free official drama episodes")
        )
        "Sports" -> listOf(
            EntertainmentItem("Cricket", "official cricket live stream highlights", "Official cricket streams and highlights"),
            EntertainmentItem("Football", "official football live stream highlights", "Official football streams and highlights"),
            EntertainmentItem("Sports highlights", "official sports highlights India", "Official sports highlights")
        )
        else -> emptyList()
    }

    fun openYoutubeSearch(query: String) {
        if (!online) {
            message = "Internet connect karke dobara try karein."
            return
        }
        val url = "https://www.youtube.com/results?search_query=" + Uri.encode(query)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        runCatching { context.startActivity(intent) }
            .onFailure { message = "YouTube/browser open nahi ho saka: ${it.message}" }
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
                        listOf("LIVE TV", "MOVIES", "WEB SERIES", "SPORTS", "OFFLINE").forEach { item ->
                            Surface(color = Color(0x3329D9FF), shape = RoundedCornerShape(20.dp)) {
                                Text(item, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
                            }
                        }
                    }
                }
            }
            Text(if (online) "Internet: Connected" else "Internet: Offline • Downloaded videos only",
                color = if (online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)

            Text("Entertainment", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Movies", "Web Series", "Sports", "Live TV", "Offline").forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category, fontSize = 11.sp) }
                    )
                }
            }

            if (selectedCategory in listOf("Movies", "Web Series", "Sports")) {
                Text(
                    when (selectedCategory) {
                        "Movies" -> "Free / official movie results"
                        "Web Series" -> "Free / official web series results"
                        else -> "Official sports streams and highlights"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                catalogue.forEach { item ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, fontWeight = FontWeight.Bold)
                                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(onClick = { openYoutubeSearch(item.search) }, enabled = online) {
                                Text("Watch")
                            }
                        }
                    }
                }
                Text("Note: Watch dabane par YouTube khulega. Sirf official/free ya authorized videos dekhein. Netflix/Hotstar paid catalogue is app mein included nahi hai.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (selectedCategory == "Live TV") {
                Text("Live TV playlist", style = MaterialTheme.typography.titleMedium)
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
                                        setRequestProperty("User-Agent", "IATV/1.0")
                                    }.getInputStream().bufferedReader().use { it.readText() }
                                }
                            }
                            result.onSuccess { text ->
                                channels = parseM3u(text)
                                message = if (channels.isEmpty()) "Playlist mein playable channel entries nahi mili." else "${channels.size} channels load hue."
                            }.onFailure { message = "Playlist load nahi hui: ${it.message}" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Load Live Channels") }
                Text("Channels (${channels.size})", style = MaterialTheme.typography.titleMedium)
                channels.forEach { channel ->
                    OutlinedButton(onClick = { playChannel(channel) }, modifier = Modifier.fillMaxWidth()) {
                        Text(channel.name)
                    }
                }
            } else {
                Button(onClick = { videoPicker.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Phone se offline video select karein")
                }
            }

            HorizontalDivider()
            Text("Now playing: $selectedTitle", style = MaterialTheme.typography.titleMedium)
            AndroidView(
                factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
                update = { it.player = player },
                modifier = Modifier.fillMaxWidth().height(220.dp)
            )
            Text(message, style = MaterialTheme.typography.bodySmall)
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
