package com.iatechnology.offlinetv

import android.app.DownloadManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class TvChannel(val name: String, val url: String)
data class CatalogueVideo(val title: String, val identifier: String, val url: String, val year: String = "", val poster: String = "", val popularity: Int = 0)
data class DownloadEntry(val id: Long, val title: String, val status: Int, val downloaded: Long, val total: Long, val uri: Uri?)

private val BG = Color(0xFF080B16)
private val CARD = Color(0xFF171D2E)
private val GOLD = Color(0xFFFFC247)
private val MUTED = Color(0xFFAAB3C7)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = android.graphics.Color.rgb(8, 11, 22)
        window.navigationBarColor = android.graphics.Color.rgb(8, 11, 22)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = GOLD, background = BG, surface = CARD)) { IATvScreen() } }
    }
}

@Composable
private fun IATvScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var online by remember { mutableStateOf(hasInternet(context)) }
    var tab by remember { mutableStateOf("Home") }
    var videos by remember { mutableStateOf(emptyList<CatalogueVideo>()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Discover free-to-watch movies.") }
    var search by remember { mutableStateOf("") }
    var youtubeSearch by remember { mutableStateOf("official free full movies") }
    var category by remember { mutableStateOf("All free films") }
    var playlist by remember { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<TvChannel>()) }
    var selected by remember { mutableStateOf<CatalogueVideo?>(null) }
    var detailsVideo by remember { mutableStateOf<CatalogueVideo?>(null) }
    val preferences = remember { context.getSharedPreferences("ia_tv_user_data", Context.MODE_PRIVATE) }
    val watchlistIds = remember { mutableStateListOf<String>().apply { addAll(preferences.getStringSet("watchlist_ids", emptySet()) ?: emptySet()) } }
    var continueId by remember { mutableStateOf(preferences.getString("continue_id", null)) }
    var continuePositionMs by remember { mutableLongStateOf(preferences.getLong("continue_position_ms", 0L)) }
    var subtitlesEnabled by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var qualityMenu by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf("Auto") }
    val trackSelector = remember { DefaultTrackSelector(context) }
    var downloads by remember { mutableStateOf(emptyList<DownloadEntry>()) }
    val player = remember { ExoPlayer.Builder(context).setTrackSelector(trackSelector).build() }

    fun play(video: CatalogueVideo) {
        val resumePosition = if (continueId == video.identifier) continuePositionMs else 0L
        selected = video; detailsVideo = null; playing = true
        continueId = video.identifier
        continuePositionMs = resumePosition
        preferences.edit().putString("continue_id", video.identifier).apply()
        player.setMediaItem(MediaItem.fromUri(video.url)); player.prepare()
        if (resumePosition > 0L) player.seekTo(resumePosition)
        player.playWhenReady = true
        message = "Loading " + video.title
    }
    fun load(type: String) {
        if (!online) { message = "Internet connect karke Refresh karein."; return }
        loading = true; message = "Scanning connected authorised free-video catalogues..."
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { fetchAuthorisedCatalogue(type, category) } }
            result.onSuccess { videos = it; message = if (it.isEmpty()) "Connected catalogues par abhi compatible licensed videos nahi mile. Refresh karein." else it.size.toString() + " authorised free titles found." }
                .onFailure { message = "Catalogue load failed: " + (it.message ?: "Network error") }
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
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { message = "Video source unavailable. Try another title." }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) message = "Now playing: " + (selected?.title ?: "Video")
                if (state == Player.STATE_ENDED) { preferences.edit().remove("continue_position_ms").apply(); continuePositionMs = 0L }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying && selected != null && player.currentPosition > 0L) {
                    continuePositionMs = player.currentPosition
                    preferences.edit().putLong("continue_position_ms", continuePositionMs).apply()
                }
            }
        }
        player.addListener(listener)
        onDispose { cm.unregisterNetworkCallback(callback); player.removeListener(listener); player.release() }
    }
    LaunchedEffect(online) { if (online && videos.isEmpty()) load("Movies") }
    LaunchedEffect(tab) {
        while (tab == "Downloads") {
            downloads = withContext(Dispatchers.IO) { queryIATvDownloads(context) }
            delay(1000)
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            play(CatalogueVideo(uri.lastPathSegment ?: "Offline video", "offline", uri.toString()))
        }
    }
    val visible = videos.filter { it.title.contains(search, true) && (tab != "My List" || watchlistIds.contains(it.identifier)) }

    fun setPlayerFullscreen(enabled: Boolean) {
        val activity = context as? ComponentActivity ?: return
        fullscreen = enabled
        activity.requestedOrientation = if (enabled) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (enabled) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        }
    }
    BackHandler(enabled = fullscreen) { setPlayerFullscreen(false) }

    Surface(Modifier.fillMaxSize(), color = BG) {
        if (fullscreen) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(
                    factory = { ctx -> PlayerView(ctx).apply {
                        this.player = player
                        useController = true
                        // Fill the complete landscape display; crop excess edges when aspect ratios differ.
                        resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    } },
                    update = { view ->
                        view.player = player
                        view.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    },
                    modifier = Modifier.fillMaxSize()
                )
                TextButton(
                    onClick = { setPlayerFullscreen(false) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                        .background(Color(0xCC171D2E), RoundedCornerShape(24.dp))
                ) {
                    Text("✕ EXIT FULL SCREEN", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        } else {
        val homeScroll = !playing && detailsVideo == null && tab in listOf("Home", "Movies", "Web Series", "My List")
        Column(if (homeScroll) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.ic_ia_tv),
                    contentDescription = "IA TV logo",
                    modifier = Modifier.size(44.dp)
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("IA TV", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
                    Text("ENTERTAINMENT • YOUR WAY", color = Color(0xFF9BA8C4), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                }
                Text(if (online) "●" else "●", color = if (online) Color(0xFF35D49A) else Color(0xFFFF8A80), fontSize = 16.sp)
            }
            OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Search movies and series...", color = MUTED) }, singleLine = true, shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedTextColor = Color.White, focusedTextColor = Color.White, unfocusedBorderColor = Color(0xFF303A50), focusedBorderColor = GOLD))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Home", "Movies", "Web Series", "TV Shows", "Sports", "Live TV", "My List", "YouTube", "Sources", "Downloads").forEach { label ->
                    FilterChip(selected = tab == label, onClick = {
                        tab = label; playing = false
                        if (label == "Home" || label == "Movies" || label == "Web Series") load(if (label == "Web Series") label else "Movies")
                    }, label = { Text(label, fontSize = 11.sp, maxLines = 1) })
                }
            }
            if (playing) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (fullscreen) setPlayerFullscreen(false); player.pause(); playing = false }) { Text("‹ BACK") }
                    Text(selected?.title ?: "Video Player", color = Color.White, maxLines = 1, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { qualityMenu = true }) { Text("⚙ $quality") }
                        DropdownMenu(expanded = qualityMenu, onDismissRequest = { qualityMenu = false }) {
                            listOf("Auto" to (Int.MAX_VALUE to Int.MAX_VALUE), "1080p" to (1920 to 1080), "720p" to (1280 to 720), "480p" to (854 to 480), "360p" to (640 to 360)).forEach { option ->
                                DropdownMenuItem(text = { Text(option.first) }, onClick = {
                                    quality = option.first
                                    trackSelector.setParameters(trackSelector.buildUponParameters().setMaxVideoSize(option.second.first, option.second.second))
                                    qualityMenu = false
                                })
                            }
                        }
                    }
                    TextButton(onClick = {
                        subtitlesEnabled = !subtitlesEnabled
                        trackSelector.setParameters(trackSelector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled))
                    }) { Text(if (subtitlesEnabled) "CC ON" else "CC OFF") }
                    TextButton(onClick = { setPlayerFullscreen(!fullscreen) }) { Text(if (fullscreen) "EXIT" else "FULL") }
                }
                AndroidView(factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true; resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT } },
                    update = { it.player = player }, modifier = if (fullscreen) Modifier.fillMaxSize().weight(1f) else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                Text("Quality selection works when the source provides multiple video renditions.", color = MUTED, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 10.sp)
                Text(message, color = MUTED, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), fontSize = 12.sp)
            } else if (detailsVideo != null) {
                val detail = detailsVideo!!
                TextButton(onClick = { detailsVideo = null }, modifier = Modifier.padding(start = 8.dp)) { Text("‹ BACK TO IA TV") }
                AsyncImage(model = detail.poster, contentDescription = detail.title, modifier = Modifier.fillMaxWidth().height(260.dp), contentScale = ContentScale.Crop)
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(detail.title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Text((detail.year.ifBlank { "FREE TO WATCH" }) + "  •  AUTHORISED FREE SOURCE", color = GOLD, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Availability depends on the rights-cleared source. IA TV only plays titles supplied by authorised free catalogues.", color = MUTED, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { play(detail) }) { Text("▶ WATCH NOW") }
                        OutlinedButton(onClick = {
                            if (watchlistIds.contains(detail.identifier)) watchlistIds.remove(detail.identifier) else watchlistIds.add(detail.identifier)
                            preferences.edit().putStringSet("watchlist_ids", watchlistIds.toSet()).apply()
                        }) { Text(if (watchlistIds.contains(detail.identifier)) "✓ IN MY LIST" else "+ MY LIST") }
                    }
                    OutlinedButton(onClick = { enqueueDownload(context, detail); message = "Download started: " + detail.title }) { Text("↓ DOWNLOAD") }
                }
            } else if (tab == "YouTube") {
                Text("YOUTUBE MOVIES", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = youtubeSearch,
                        onValueChange = { youtubeSearch = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Search YouTube movies") }
                    )
                    Button(onClick = { if (youtubeSearch.isNotBlank()) search = youtubeSearch }) { Text("SEARCH") }
                }
                Text("Official YouTube search and playback stay inside the YouTube player in IA TV when the uploader allows embedding. YouTube videos cannot be exported to Gallery by IA TV; use YouTube's own offline feature where available. IA TV Gallery downloads are only for separately licensed direct video files.",
                    color = MUTED, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                key(search, tab) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = true
                                webChromeClient = WebChromeClient()
                                webViewClient = WebViewClient()
                                val q = URLEncoder.encode(if (search.isBlank()) youtubeSearch else search, "UTF-8")
                                loadUrl("https://m.youtube.com/results?search_query=" + q)
                            }
                        },
                        update = { view ->
                            val q = URLEncoder.encode(if (search.isBlank()) youtubeSearch else search, "UTF-8")
                            val target = "https://m.youtube.com/results?search_query=" + q
                            if (view.url != target && view.url?.contains("/results?search_query=") != true) view.loadUrl(target)
                        },
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            } else if (tab == "Sources") {
                Text("AUTHORISED WATCH SOURCES", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                Text("IA TV links to official services. Free titles and playback depend on each provider, region and its terms.", color = MUTED, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp))
                Button(
                    onClick = {
                        category = "All free films"
                        tab = "Movies"
                        load("Movies")
                    },
                    enabled = online && !loading,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(if (loading) "SCANNING SOURCES..." else "SCAN ALL CONNECTED FREE SOURCES")
                }
                Text(
                    "Auto-scan currently verifies public-domain / Creative Commons licence metadata and direct MP4 availability on Internet Archive. Other services are opened through their official apps or websites; IA TV does not scrape unknown or unauthorised servers.",
                    color = MUTED, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                val sources = listOf(
                    Triple("Internet Archive", "Public-domain / Creative Commons videos; IA TV checks licence metadata and direct MP4 availability.", "https://archive.org/details/movies"),
                    Triple("Wikimedia Commons", "Free-licensed video files; IA TV checks licence metadata and supported MP4/WebM formats.", "https://commons.wikimedia.org/wiki/Category:Videos"),
                    Triple("YouTube", "Search official movie channels and free-to-watch uploads. Playback is handled by YouTube.", "https://www.youtube.com/results?search_query=official+free+full+movies"),
                    Triple("WAVES by Prasar Bharati", "Indian public broadcaster's digital platform; availability varies by title.", "https://wavespb.com/"),
                    Triple("MX Player", "Official movies and series service; catalogue and region availability may vary.", "https://www.mxplayer.in/"),
                    Triple("Plex", "Free ad-supported and personal-media options where available.", "https://www.plex.tv/watch-free/"),
                    Triple("Dailymotion", "Use official rights-holder channels; not every upload is authorised.", "https://www.dailymotion.com/")
                )
                androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp)) {
                    items(sources.size) { i ->
                        val source = sources[i]
                        Card(colors = CardDefaults.cardColors(containerColor = CARD), modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.third))) }
                                .onFailure { message = "Could not open provider." }
                        }) {
                            Column(Modifier.padding(14.dp)) {
                                Text(source.first + "  ↗", color = GOLD, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(source.second, color = MUTED, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                            }
                        }
                    }
                    item {
                        Text("IMPORTANT", color = GOLD, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
                        Text("Netflix, Prime Video, JioHotstar and other paid OTT services require their own authorised app/account or subscription. IA TV cannot copy protected streams. Unknown third-party movie-server links are not automatically trusted or scraped. YouTube search and playback remain inside the YouTube web player; downloads follow YouTube controls.", color = MUTED, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                }
            } else if (tab == "TV Shows") {
                Text("TV SHOWS & SERIES", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                Text("Official free and broadcaster catalogues. Availability varies by country and provider.", color = MUTED, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp))
                val showSources = listOf(
                    "WAVES — Doordarshan programmes" to "https://www.wavespb.com/",
                    "Prasar Bharati — DD archives & shows" to "https://prasarbharati.gov.in/en/",
                    "Plex — Free TV & series catalogue" to "https://watch.plex.tv/",
                    "Internet Archive — Public-domain video" to "https://archive.org/details/movies"
                )
                androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp)) {
                    items(showSources.size) { i ->
                        val source = showSources[i]
                        Card(colors = CardDefaults.cardColors(containerColor = CARD), modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.second))) }
                                .onFailure { message = "Could not open official provider." }
                        }) {
                            Column(Modifier.padding(14.dp)) {
                                Text(source.first + "  ↗", color = GOLD, fontWeight = FontWeight.Bold)
                                Text("Open provider catalogue", color = MUTED, fontSize = 11.sp)
                            }
                        }
                    }
                }
            } else if (tab == "Sports") {
                Text("SPORTS", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                Text("Official sports video and live coverage links. Match availability is controlled by rights holders.", color = MUTED, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp))
                val sportsSources = listOf(
                    "FIFA+" to "https://www.plus.fifa.com/",
                    "Olympics — Official video" to "https://olympics.com/en/video",
                    "ICC — Official cricket" to "https://www.icc-cricket.com/",
                    "Red Bull TV — Sports & events" to "https://www.redbull.com/int-en/tv",
                    "NASA Live — Space events" to "https://www.nasa.gov/live/"
                )
                androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp)) {
                    items(sportsSources.size) { i ->
                        val source = sportsSources[i]
                        Card(colors = CardDefaults.cardColors(containerColor = CARD), modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clickable {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.second))) }
                                .onFailure { message = "Could not open official sports provider." }
                        }) {
                            Column(Modifier.padding(14.dp)) {
                                Text(source.first + "  ↗", color = GOLD, fontWeight = FontWeight.Bold)
                                Text("Official sports destination • rights and region restrictions may apply", color = MUTED, fontSize = 11.sp)
                            }
                        }
                    }
                }
            } else if (tab == "Live TV") {
                Text("LIVE TV", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                Text("Official broadcaster pages", color = GOLD, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
                val officialPages = listOf(
                    "Prasar Bharati — DD Live TV" to "https://prasarbharati.gov.in/en/live-tv/",
                    "WAVES — Doordarshan & regional services" to "https://prasarbharati.gov.in/en/waves/",
                    "DD Channels — official directory" to "https://prasarbharati.gov.in/en/dd-channels/",
                    "DD Free Dish — free-to-air information" to "https://prasarbharati.gov.in/en/free-dish/",
                    "Sansad TV" to "https://sansadtv.nic.in/",
                    "Al Jazeera English Live" to "https://www.aljazeera.com/video/live/",
                    "NASA Live / NASA+" to "https://www.nasa.gov/live/",
                    "JioTV — access subject to eligibility" to "https://www.jiotv.com/",
                    "JioHotstar — access subject to plan" to "https://www.jiohotstar.com/",
                    "ZEE5 — access subject to plan" to "https://www.zee5.com/",
                    "Sony LIV — access subject to plan" to "https://www.sonyliv.com/"
                )
                androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.weight(1f)) {
                    items(officialPages.size) { i ->
                        val item = officialPages[i]
                        Text(item.first + "  ↗", color = Color.White, modifier = Modifier.fillMaxWidth().clickable {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.second))) }
                                .onFailure { message = "Could not open broadcaster page." }
                        }.padding(horizontal = 16.dp, vertical = 11.dp))
                        Divider(color = Color(0xFF263249))
                    }
                    item {
                        Text("YOUR AUTHORIZED M3U PLAYLIST", color = GOLD, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                        OutlinedTextField(value = playlist, onValueChange = { playlist = it }, label = { Text("Authorized M3U playlist HTTPS URL") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                        Button(onClick = {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { runCatching {
                                    val connection = URL(playlist).openConnection() as HttpURLConnection
                                    connection.connectTimeout = 10000
                                    connection.readTimeout = 15000
                                    try {
                                        require(connection.responseCode in 200..299) { "HTTP " + connection.responseCode }
                                        connection.inputStream.bufferedReader().use { it.readText() }.let(::parseM3u)
                                    } finally { connection.disconnect() }
                                } }
                                result.onSuccess { channels = it; message = it.size.toString() + " authorized playlist channels loaded." }
                                    .onFailure { message = "Playlist load failed: " + (it.message ?: "Check the URL.") }
                            }
                        }, enabled = online && playlist.startsWith("https://"), modifier = Modifier.padding(16.dp)) { Text("Load channels") }
                        Text(message, color = MUTED, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    items(channels.size) { i ->
                        Text(channels[i].name, color = Color.White, modifier = Modifier.fillMaxWidth().clickable {
                            val channel = channels[i]; play(CatalogueVideo(channel.name, channel.url, channel.url))
                        }.padding(16.dp))
                    }
                }
            } else if (tab == "Downloads") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("MY DOWNLOADS", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { downloads = queryIATvDownloads(context) }) { Text("Refresh") }
                }
                Button(onClick = { picker.launch(arrayOf("video/*")) }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Import video from phone") }
                if (downloads.isEmpty()) Text("Permitted direct video downloads are saved to your phone in Movies/IA TV and should appear in Gallery/Photos. YouTube offline videos remain inside YouTube.", color = MUTED, modifier = Modifier.padding(18.dp))
                androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(12.dp)) {
                    items(downloads.size) { index ->
                        val item = downloads[index]
                        Card(colors = CardDefaults.cardColors(containerColor = CARD), modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(item.title, color = Color.White, fontWeight = FontWeight.Bold)
                                val percent = if (item.total > 0L) (item.downloaded.toFloat() / item.total.toFloat()).coerceIn(0f, 1f) else 0f
                                if (item.status == DownloadManager.STATUS_RUNNING || item.status == DownloadManager.STATUS_PAUSED || item.status == DownloadManager.STATUS_PENDING) {
                                    LinearProgressIndicator(progress = { percent }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                                    Text(if (item.total > 0L) "${(percent * 100).toInt()}% • ${item.downloaded / 1048576} / ${item.total / 1048576} MB" else "Preparing download...", color = MUTED, fontSize = 11.sp)
                                } else if (item.status == DownloadManager.STATUS_SUCCESSFUL) {
                                    Text("Downloaded • Saved in Movies/IA TV • visible in Gallery/Photos", color = Color(0xFF63D99B), fontSize = 11.sp)
                                } else {
                                    Text("Download failed or stopped. Remove and retry from the movie page.", color = Color(0xFFFF8A80), fontSize = 11.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (item.status == DownloadManager.STATUS_SUCCESSFUL && item.uri != null) {
                                        Button(onClick = { play(CatalogueVideo(item.title, "download-${item.id}", item.uri.toString())) }) { Text("▶ Play offline") }
                                    }
                                    OutlinedButton(onClick = {
                                        (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(item.id)
                                        downloads = queryIATvDownloads(context)
                                    }) { Text("Remove") }
                                }
                            }
                        }
                    }
                }
            } else {
                val featured = visible.firstOrNull() ?: videos.firstOrNull()
                if (tab == "Home" && search.isBlank()) {
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
                            .height(250.dp).background(
                                Brush.linearGradient(listOf(Color(0xFF5A174D), Color(0xFF1D4568), Color(0xFF0B1225))),
                                RoundedCornerShape(22.dp)
                            )
                    ) {
                        if (!featured?.poster.isNullOrBlank()) {
                            AsyncImage(
                                model = featured?.poster,
                                contentDescription = "Featured IA TV title",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            Box(Modifier.fillMaxSize().background(
                                Brush.horizontalGradient(listOf(Color(0xEE080B16), Color(0x99080B16), Color(0x22080B16)))
                            ))
                        }
                        Column(
                            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text("IA TV ORIGINALS & FREE ENTERTAINMENT", color = Color(0xFF65B9FF), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.1.sp)
                            Text(
                                featured?.title ?: "Entertainment, all in one place",
                                color = Color.White, fontSize = 25.sp, lineHeight = 29.sp,
                                fontWeight = FontWeight.Black, maxLines = 2
                            )
                            Text("Movies  •  Series  •  Live TV", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                Button(onClick = { if (featured != null) play(featured) else load("Movies") }) {
                                    Text(if (featured != null) "▶  WATCH NOW" else "EXPLORE")
                                }
                                OutlinedButton(onClick = { load("Movies") }, enabled = online && !loading) {
                                    Text("DISCOVER")
                                }
                            }
                        }
                    }
                }
                val continueVideo = videos.firstOrNull { it.identifier == continueId }
                if (tab == "Home" && continueVideo != null && search.isBlank()) {
                    Text("CONTINUE WATCHING", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 5.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Card(
                            modifier = Modifier.width(132.dp).clickable { detailsVideo = continueVideo },
                            colors = CardDefaults.cardColors(containerColor = CARD),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            AsyncImage(
                                model = continueVideo.poster,
                                contentDescription = continueVideo.title,
                                modifier = Modifier.fillMaxWidth().height(92.dp),
                                contentScale = ContentScale.Crop
                            )
                            Text(continueVideo.title, color = Color.White, fontSize = 11.sp, maxLines = 2,
                                modifier = Modifier.padding(8.dp))
                            Text("RESUME", color = GOLD, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
                        }
                    }
                }
                if (tab != "Web Series") {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("All free films", "Bollywood", "Hollywood Hindi", "South Hindi").forEach { item ->
                            FilterChip(
                                selected = category == item,
                                onClick = { category = item; load("Movies") },
                                label = { Text(item, fontSize = 11.sp, maxLines = 1) }
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 9.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (tab == "Web Series") "WEB SERIES" else if (tab == "Home") "POPULAR FREE PICKS" else category.uppercase(),
                            color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp
                        )
                        Text("Free-to-watch titles from authorised sources", color = MUTED, fontSize = 10.sp)
                    }
                    TextButton(onClick = { load(if (tab == "Web Series") "Web Series" else "Movies") }, enabled = online && !loading) {
                        Text("Refresh")
                    }
                }
                Text(message, color = MUTED, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp))
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                if (visible.isEmpty() && !loading) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No playable titles found", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Try another category or refresh the authorised free catalogues.", color = MUTED, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { load(if (tab == "Web Series") "Web Series" else "Movies") }, enabled = online && !loading) {
                            Text("TRY AGAIN")
                        }
                    }
                }
                if (tab == "Home") {
                    VideoRail("TRENDING", visible.sortedByDescending { it.popularity }.take(12), onSelect = { detailsVideo = it })
                    VideoRail("POPULAR PICKS", visible.take(12), onSelect = { detailsVideo = it })
                    VideoRail("NEW RELEASES", visible.sortedByDescending { it.year.toIntOrNull() ?: 0 }.take(12), onSelect = { detailsVideo = it })
                    Text("EXPLORE MOVIES", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp,
                        modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 4.dp))
                }
                if (tab != "Home") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    visible.chunked(2).forEach { rowVideos ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowVideos.forEach { video ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = CARD),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(0.70f)
                                        .background(Color(0xFF242B40)).clickable { detailsVideo = video }
                                ) {
                                    if (video.poster.isNotBlank()) {
                                        AsyncImage(
                                            model = video.poster,
                                            contentDescription = video.title,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                    Box(
                                        Modifier.align(Alignment.BottomStart).fillMaxWidth().height(54.dp)
                                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD080B16))))
                                    )
                                    Text(
                                        "FREE",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.align(Alignment.TopStart).padding(7.dp)
                                            .background(Color(0xCC16865B), RoundedCornerShape(5.dp))
                                            .padding(horizontal = 7.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    video.title,
                                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                                    lineHeight = 16.sp, maxLines = 2,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp).heightIn(min = 34.dp)
                                )
                                Text(
                                    video.year.ifBlank { "FREE TO WATCH" },
                                    color = MUTED, fontSize = 9.sp,
                                    modifier = Modifier.padding(horizontal = 9.dp)
                                )
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Button(
                                        onClick = { detailsVideo = video },
                                        modifier = Modifier.weight(1f).height(36.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) { Text("DETAILS", fontSize = 10.sp, maxLines = 1) }
                                    OutlinedButton(
                                        onClick = { enqueueDownload(context, video); message = "Download started: " + video.title },
                                        modifier = Modifier.weight(1f).height(36.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) { Text("↓ Save", fontSize = 10.sp, maxLines = 1) }
                                }
                            }
                        }
                            }
                            if (rowVideos.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                }
            }
            if (!playing) Text("FREE & LICENSED TITLES  •  IA TV", color = Color(0xFF8792A8), fontSize = 9.sp, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp))
        }
        }
    }
}


@Composable
private fun VideoRail(title: String, items: List<CatalogueVideo>, onSelect: (CatalogueVideo) -> Unit) {
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp,
            modifier = Modifier.padding(start = 16.dp, bottom = 7.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            items.forEach { video ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = CARD),
                    modifier = Modifier.width(132.dp).clickable { onSelect(video) }
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.70f).background(Color(0xFF202B42))) {
                        if (video.poster.isNotBlank()) AsyncImage(
                            model = video.poster, contentDescription = video.title,
                            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
                        )
                        Text("FREE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.align(Alignment.TopStart).padding(7.dp)
                                .background(Color(0xCC16865B), RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 4.dp))
                    }
                    Text(video.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                        maxLines = 2, modifier = Modifier.padding(8.dp).heightIn(min = 32.dp))
                    Text(video.year.ifBlank { "FREE TO WATCH" }, color = MUTED, fontSize = 9.sp,
                        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
                }
            }
        }
    }
}

private suspend fun fetchOwnerCatalogue(): List<CatalogueVideo> {
    val base = BuildConfig.IA_TV_API_BASE_URL.trim().trimEnd('/')
    if (base.isBlank()) return emptyList()
    val root = JSONArray(httpGet("$base/api/videos"))
    val result = mutableListOf<CatalogueVideo>()
    for (i in 0 until root.length().coerceAtMost(1000)) {
        val item = root.optJSONObject(i) ?: continue
        val id = item.optString("id")
        val title = item.optString("title")
        val stream = item.optString("stream_url")
        if (id.isBlank() || title.isBlank() || stream.isBlank()) continue
        val kind = item.optString("kind")
        result.add(CatalogueVideo(title, "owner:$id", base + stream, kind, ""))
    }
    return result
}

private suspend fun fetchAuthorisedCatalogue(type: String, category: String): List<CatalogueVideo> = coroutineScope {
    // Merge owner-published videos with rights-cleared public catalogues.
    val owner = async(Dispatchers.IO) { runCatching { fetchOwnerCatalogue() }.getOrDefault(emptyList()) }
    val archive = async(Dispatchers.IO) { runCatching { fetchArchiveCatalogue(type, category) }.getOrDefault(emptyList()) }
    val commons = async(Dispatchers.IO) { runCatching { fetchWikimediaCatalogue(type, category) }.getOrDefault(emptyList()) }
    (owner.await().filter { type != "Web Series" || it.year == "Web Series" } + archive.await() + commons.await())
        .distinctBy { it.url }
        .sortedBy { it.title.lowercase() }
        .take(60)
}

private suspend fun fetchWikimediaCatalogue(type: String, category: String): List<CatalogueVideo> {
    val searchTerm = if (type == "Web Series") "filetype:video episode" else "filetype:video film"
    val endpoint = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=" +
        Uri.encode(searchTerm) + "&gsrlimit=40&prop=imageinfo&iiprop=url|mime|extmetadata&iiurlwidth=500&format=json"
    val root = JSONObject(httpGet(endpoint))
    val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
    val results = mutableListOf<CatalogueVideo>()
    val keys = pages.keys()
    while (keys.hasNext()) {
        val page = pages.optJSONObject(keys.next()) ?: continue
        val title = page.optString("title").removePrefix("File:")
        val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
        val mime = info.optString("mime")
        val directUrl = info.optString("url")
        if (!mime.startsWith("video/") || !(mime.contains("webm", true) || mime.contains("mp4", true))) continue
        if (directUrl.isBlank()) continue
        val metadata = info.optJSONObject("extmetadata") ?: continue
        val license = metadata.optJSONObject("LicenseUrl")?.optString("value").orEmpty()
        val licenseName = metadata.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
        val rights = (license + " " + licenseName).lowercase()
        if (!(rights.contains("creativecommons.org") || rights.contains("public domain") || rights.contains("cc0"))) continue
        val searchable = (title + " " + metadata.optJSONObject("ImageDescription")?.optString("value").orEmpty()).replace(Regex("<[^>]*>"), " ")
        if (category == "Bollywood" && !searchable.contains(Regex("hindi|bollywood", RegexOption.IGNORE_CASE))) continue
        if (category == "Hollywood Hindi" && !(searchable.contains(Regex("hollywood|english|film", RegexOption.IGNORE_CASE)) && searchable.contains(Regex("hindi|dub", RegexOption.IGNORE_CASE)))) continue
        if (category == "South Hindi" && !(searchable.contains(Regex("tamil|telugu|malayalam|kannada", RegexOption.IGNORE_CASE)) && searchable.contains(Regex("hindi|dub", RegexOption.IGNORE_CASE)))) continue
        val thumb = info.optString("thumburl").ifBlank { "" }
        results.add(CatalogueVideo(title, page.optString("pageid"), directUrl, "", thumb))
    }
    return results
}

private suspend fun fetchArchiveCatalogue(type: String, category: String): List<CatalogueVideo> = coroutineScope {
    // Internet Archive is used only for files carrying an explicit public-domain or Creative Commons licence.
    // Language/category labels are applied only when the archive metadata itself contains matching evidence.
    val categoryQuery = when (category) {
        "Bollywood" -> " AND (title:bollywood OR title:hindi OR subject:hindi)"
        "Hollywood Hindi" -> " AND (title:hollywood OR title:english OR subject:hollywood OR subject:hindi)"
        "South Hindi" -> " AND (title:tamil OR title:telugu OR title:malayalam OR title:kannada OR subject:tamil OR subject:telugu OR subject:malayalam OR subject:kannada OR subject:hindi)"
        else -> ""
    }
    val seriesQuery = " AND (title:episode OR title:series OR title:season OR title:serial)"
    val query = "mediatype:movies" + if (type == "Web Series") seriesQuery else categoryQuery
    val endpoint = "https://archive.org/advancedsearch.php?q=" + Uri.encode(query) + "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=downloads&rows=100&page=1&output=json&sort[]=downloads+desc"
    val docs = JSONObject(httpGet(endpoint)).getJSONObject("response").getJSONArray("docs")
    (0 until docs.length()).map { docs.getJSONObject(it) }.map { doc -> async(Dispatchers.IO) {
        runCatching {
            val id = doc.optString("identifier")
            if (id.isBlank()) return@runCatching null
            val meta = JSONObject(httpGet("https://archive.org/metadata/" + Uri.encode(id)))
            val metadata = meta.optJSONObject("metadata") ?: return@runCatching null
            val license = metadata.optString("licenseurl").trim()
            if (license.isBlank() || (!license.contains("publicdomain", true) && !license.contains("creativecommons.org", true))) return@runCatching null
            val searchableMetadata = buildString {
                append(doc.optString("title")); append(' ')
                append(metadata.optString("description")); append(' ')
                val subjects = metadata.opt("subject")
                if (subjects is org.json.JSONArray) for (k in 0 until subjects.length()) append(subjects.optString(k)).append(' ')
                else append(subjects?.toString() ?: "")
            }
            if (category == "Bollywood" && !searchableMetadata.contains(Regex("hindi|bollywood", RegexOption.IGNORE_CASE))) return@runCatching null
            if (category == "Hollywood Hindi" && !(searchableMetadata.contains(Regex("hollywood|english", RegexOption.IGNORE_CASE)) && searchableMetadata.contains(Regex("hindi|dub", RegexOption.IGNORE_CASE)))) return@runCatching null
            if (category == "South Hindi" && !(searchableMetadata.contains(Regex("tamil|telugu|malayalam|kannada", RegexOption.IGNORE_CASE)) && searchableMetadata.contains(Regex("hindi|dub", RegexOption.IGNORE_CASE)))) return@runCatching null
            if (type == "Web Series") {
                val title = doc.optString("title", id)
                if (!title.contains("episode", true) && !title.contains("series", true) &&
                    !title.contains("season", true) && !title.contains("serial", true)) return@runCatching null
            }
            val files = meta.optJSONArray("files") ?: return@runCatching null
            var chosen = ""
            for (j in 0 until files.length()) {
                val file = files.optJSONObject(j) ?: continue
                val name = file.optString("name")
                if (name.endsWith(".mp4", true) && !name.contains("sample", true) &&
                    (file.optString("format").contains("MPEG4", true) || file.optString("format").contains("MP4", true))) { chosen = name; break }
            }
            if (chosen.isBlank()) return@runCatching null
            val encoded = chosen.split("/").joinToString("/") { Uri.encode(it) }
            CatalogueVideo(doc.optString("title", id), id, "https://archive.org/download/" + Uri.encode(id) + "/" + encoded,
                doc.optString("year"), "https://archive.org/services/img/" + Uri.encode(id), doc.optInt("downloads", 0))
        }.getOrNull()
    } }.awaitAll().filterNotNull().take(30)
}
private fun httpGet(address: String): String {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 12000; connection.readTimeout = 15000
    connection.setRequestProperty("User-Agent", "IATV-Android/3.0")
    return try {
        if (connection.responseCode !in 200..299) error("HTTP " + connection.responseCode)
        connection.inputStream.bufferedReader().use { it.readText() }
    } finally { connection.disconnect() }
}
private fun enqueueDownload(context: Context, video: CatalogueVideo): Long {
    val path = video.url.substringBefore("?").lowercase()
    val extension = if (path.endsWith(".webm")) ".webm" else ".mp4"
    val request = DownloadManager.Request(Uri.parse(video.url)).setTitle(video.title).setDescription("IA TV • Authorized free video")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_MOVIES, "IA TV/" + safeFileName(video.title) + extension)
        .setAllowedOverMetered(true).setAllowedOverRoaming(false)
    return (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
}
private fun queryIATvDownloads(context: Context): List<DownloadEntry> {
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val cursor = manager.query(DownloadManager.Query()) ?: return emptyList()
    return cursor.use { c ->
        val result = mutableListOf<DownloadEntry>()
        while (c.moveToNext()) {
            val id = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
            val title = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: "IA TV video"
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val downloaded = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val uri = if (status == DownloadManager.STATUS_SUCCESSFUL) manager.getUriForDownloadedFile(id) else null
            val localUri = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)) ?: ""
            if (localUri.contains("/IA%20TV/", true) || localUri.contains("/IA TV/", true)) {
                result.add(DownloadEntry(id, title, status, downloaded, total, uri))
            }
        }
        result.reversed()
    }
}
private fun safeFileName(value: String) = value.replace(Regex("[^A-Za-z0-9._ -]"), "").trim().take(80).ifBlank { "IA-TV-video" }
private fun parseM3u(content: String): List<TvChannel> {
    val result = mutableListOf<TvChannel>(); var name = "Live channel"
    content.lineSequence().map { it.trim() }.forEach { line ->
        when {
            line.startsWith("#EXTINF", true) -> name = line.substringAfterLast(",").ifBlank { "Live channel" }
            line.startsWith("http://") || line.startsWith("https://") -> { result.add(TvChannel(name, line)); name = "Live channel" }
        }
    }
    return result
}
private fun hasInternet(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
