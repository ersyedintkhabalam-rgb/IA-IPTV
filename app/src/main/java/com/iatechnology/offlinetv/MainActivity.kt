package com.iatechnology.offlinetv

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class TvChannel(val name: String, val url: String)
data class CatalogueVideo(val title: String, val identifier: String, val url: String, val year: String = "")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { IATvScreen() } }
    }
}

@Composable
private fun IATvScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var online by remember { mutableStateOf(hasInternet(context)) }
    var category by remember { mutableStateOf("Movies") }
    var videos by remember { mutableStateOf(emptyList<CatalogueVideo>()) }
    var loading by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("Free public-domain movies load automatically.") }
    var playlistUrl by remember { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<TvChannel>()) }
    var selectedTitle by remember { mutableStateOf("Choose a movie or video") }
    val player = remember { ExoPlayer.Builder(context).build() }

    fun play(url: String, title: String) {
        selectedTitle = title
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.playWhenReady = true
        notice = "Playing: $title"
    }

    fun loadCatalogue(type: String) {
        if (!online) { notice = "Internet connect karke refresh karein."; return }
        loading = true
        notice = "Free legal $type catalogue load ho raha hai..."
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { fetchArchiveCatalogue(type) } }
            result.onSuccess {
                videos = it
                notice = if (it.isEmpty()) "Abhi is category mein playable public-domain videos nahi mile. Refresh karein." else "${it.size} free videos ready. Play ya Download karein."
            }.onFailure { notice = "Catalogue load nahi hua: ${it.message}" }
            loading = false
        }
    }

    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = hasInternet(context) }
            override fun onLost(network: Network) { online = hasInternet(context) }
        }
        cm.registerDefaultNetworkCallback(callback)
        onDispose { cm.unregisterNetworkCallback(callback); player.release() }
    }

    LaunchedEffect(category, online) {
        if (category == "Movies" || category == "Web Series") loadCatalogue(category)
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            play(uri.toString(), uri.lastPathSegment ?: "Offline video")
        }
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF070B1D)) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF10183A))
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(listOf(Color(0xFF07132D), Color(0xFF28205C), Color(0xFF063B53))))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("👑 IA TECHNOLOGY PRESENTS", color = Color(0xFFFFD34E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("IA TV", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Black)
                    Text("FREE MOVIES  •  SERIES  •  LIVE TV", color = Color(0xFFB8F4FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Legal free entertainment, ready to watch", color = Color(0xFFFFD34E), fontSize = 12.sp)
                }
            }
            Text(if (online) "● Internet connected" else "● Offline • downloaded videos only",
                color = if (online) Color(0xFF69E6A6) else Color(0xFFFF8A80))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Movies", "Web Series", "Live TV", "Offline").forEach { tab ->
                    FilterChip(
                        selected = category == tab,
                        onClick = { category = tab },
                        label = { Text(tab, fontSize = 11.sp) }
                    )
                }
            }

            when (category) {
                "Movies", "Web Series" -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Free $category", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { loadCatalogue(category) }, enabled = online && !loading) { Text("Refresh") }
                    }
                    Text("Internet Archive public-domain catalogue • availability changes", color = Color(0xFFB9C3DF), style = MaterialTheme.typography.bodySmall)
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(videos, key = { it.identifier }) { item ->
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF151F3D))) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text(item.title, color = Color.White, fontWeight = FontWeight.Bold)
                                    Text("Public domain • Internet Archive ${item.year}", color = Color(0xFFB9C3DF), style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { play(item.url, item.title) }, enabled = online, modifier = Modifier.weight(1f)) { Text("▶ Play") }
                                        OutlinedButton(onClick = {
                                            enqueueDownload(context, item)
                                            notice = "Download started: ${item.title} — phone ke Downloads/Movies folder mein milega."
                                        }, enabled = online, modifier = Modifier.weight(1f)) { Text("↓ Download") }
                                    }
                                }
                            }
                        }
                    }
                }
                "Live TV" -> {
                    Text("Live TV playlist", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(value = playlistUrl, onValueChange = { playlistUrl = it }, label = { Text("Your licensed M3U playlist URL") }, modifier = Modifier.fillMaxWidth())
                    Button(enabled = online && playlistUrl.startsWith("https://"), onClick = {
                        scope.launch {
                            val parsed = withContext(Dispatchers.IO) { runCatching { URL(playlistUrl).readText().let(::parseM3u) } }
                            parsed.onSuccess { channels = it; notice = "${it.size} channels loaded." }.onFailure { notice = "Playlist load failed: ${it.message}" }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Load channels") }
                    LazyColumn(Modifier.weight(1f)) { items(channels) { c ->
                        OutlinedButton(onClick = { play(c.url, c.name) }, modifier = Modifier.fillMaxWidth()) { Text(c.name) }
                    } }
                }
                else -> {
                    Text("Offline videos", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text("Phone mein downloaded ya saved video select karke bina internet dekhein.", color = Color(0xFFB9C3DF))
                    Button(onClick = { videoPicker.launch(arrayOf("video/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Choose video from phone") }
                    Spacer(Modifier.weight(1f))
                }
            }

            Text("Now playing: $selectedTitle", color = Color.White, fontWeight = FontWeight.Bold)
            AndroidView(factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
                update = { it.player = player }, modifier = Modifier.fillMaxWidth().height(190.dp))
            Text(notice, color = Color(0xFFB9C3DF), style = MaterialTheme.typography.bodySmall)
            Text("Only public-domain/authorized videos are listed. Paid Netflix/Hotstar titles and unauthorized copies are not included.",
                color = Color(0xFFFFD580), style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun fetchArchiveCatalogue(type: String): List<CatalogueVideo> {
    val query = if (type == "Web Series") {
        "mediatype:movies AND licenseurl:*publicdomain* AND (title:episode OR title:series OR title:season OR title:serial)"
    } else {
        "mediatype:movies AND licenseurl:*publicdomain*"
    }
    val searchUrl = "https://archive.org/advancedsearch.php?q=" + Uri.encode(query) +
        "&fl[]=identifier&fl[]=title&fl[]=year&rows=200&page=1&output=json"
    val root = JSONObject(httpGet(searchUrl))
    val docs = root.getJSONObject("response").getJSONArray("docs")
    val output = mutableListOf<CatalogueVideo>()
    for (i in 0 until docs.length()) {
        val doc = docs.getJSONObject(i)
        val titleText = doc.optString("title")
        val looksLikeSeries = Regex("(series|episode|season|serial|chapter)", RegexOption.IGNORE_CASE).containsMatchIn(titleText)
        if (type == "Movies" && looksLikeSeries) continue
        val id = doc.optString("identifier")
        if (id.isBlank()) continue
        runCatching {
            val meta = JSONObject(httpGet("https://archive.org/metadata/" + Uri.encode(id)))
            val files = meta.optJSONArray("files") ?: return@runCatching
            var chosen = ""
            for (j in 0 until files.length()) {
                val f = files.optJSONObject(j) ?: continue
                val name = f.optString("name")
                val format = f.optString("format")
                if (name.endsWith(".mp4", true) && !name.contains("sample", true) &&
                    (format.contains("MPEG4", true) || format.contains("MP4", true))) {
                    chosen = name
                    break
                }
            }
            if (chosen.isNotBlank()) {
                val encodedPath = chosen.split("/").joinToString("/") { Uri.encode(it) }
                output += CatalogueVideo(
                    title = doc.optString("title", id).ifBlank { id },
                    identifier = id,
                    url = "https://archive.org/download/${Uri.encode(id)}/$encodedPath",
                    year = doc.optString("year", "")
                )
            }
        }
    }
    return output.take(30)
}

private fun httpGet(address: String): String {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 15000
    connection.readTimeout = 20000
    connection.setRequestProperty("User-Agent", "IATV-Android/2.0")
    return try {
        if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
        connection.inputStream.bufferedReader().use { it.readText() }
    } finally { connection.disconnect() }
}

private fun enqueueDownload(context: Context, item: CatalogueVideo) {
    val request = DownloadManager.Request(Uri.parse(item.url))
        .setTitle(item.title)
        .setDescription("IA TV • Free public-domain video")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_MOVIES, "IA TV/${safeFileName(item.title)}.mp4")
        .setAllowedOverMetered(true)
        .setAllowedOverRoaming(false)
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    manager.enqueue(request)
}

private fun safeFileName(value: String): String =
    value.replace(Regex("[^A-Za-z0-9._ -]"), "").trim().take(80).ifBlank { "IA-TV-video" }

private fun parseM3u(content: String): List<TvChannel> {
    val result = mutableListOf<TvChannel>()
    var name = "Live channel"
    content.lineSequence().map { it.trim() }.forEach { line ->
        when {
            line.startsWith("#EXTINF", true) -> name = line.substringAfterLast(",").ifBlank { "Live channel" }
            line.startsWith("http://") || line.startsWith("https://") -> { result += TvChannel(name, line); name = "Live channel" }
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
