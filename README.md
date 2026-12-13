# IA-IPTV

IA TECHNOLOGY's responsive IPTV-style web player and official broadcaster directory.

## Features
- Responsive desktop and mobile interface
- M3U playlist parser and direct HLS playback (where the broadcaster permits browser playback)
- Expanded Indian TV directory: Doordarshan, DD News/DD National/DD India/DD Sports, Sansad TV, selected Indian news-channel live directories, and licensed TV/OTT services (JioTV, JioHotstar, ZEE5, Sony LIV, Tata Play, Airtel Xstream Play, YuppTV)
- Official broadcaster directory: opens the broadcaster's own live page instead of copying or re-streaming its video
- Search, category labels, favourites saved on this device
- Installable PWA manifest and basic offline shell cache
- GitHub Actions workflow for GitHub Pages deployment

## Official watch directory
The included official directory links to:
- Al Jazeera English live page: https://www.aljazeera.com/video/live/
- NASA Live: https://www.nasa.gov/live/

These are links to the broadcasters' own pages, not direct stream URLs. Availability, sign-in, territory rules and embedding permissions remain controlled by each broadcaster. NASA lists its free NASA+ service and other official viewing options on its site.

## Add your own authorized playlist
Edit `index.m3u`:

```m3u
#EXTM3U
#EXTINF:-1 tvg-name="Your Channel" group-title="News",Your Channel
https://your-authorized-provider.example/live/channel.m3u8
```

Only add streams you own or have explicit permission to use and redistribute. A publicly accessible URL or a community playlist is not proof of a redistribution licence. The starter playlist intentionally contains no unverified direct channel streams. The directory contains official portals and licensed platform links, not a claim that every Indian TV channel is freely streamable or included in every subscription.

## Run and deploy
Serve the repository with a static web server; do not open `index.html` directly as a `file://` URL because browsers block local fetches. GitHub Actions is configured in `.github/workflows/deploy-pages.yml`. In GitHub, open **Settings → Pages** and select **GitHub Actions** as the build and deployment source if it is not already selected. The first deployment then runs from the workflow.

## Limitations
- HLS playback depends on stream format, CORS headers, DRM, browser support and regional availability.
- The official broadcaster pages open in a new tab because their content is not licensed here for rehosting.
- No account system, EPG programme guide, backend, subscriptions or paid-channel access is included.
- Offline mode caches the app shell only; live video requires an internet connection.

## Rights and takedown
IA IPTV does not host or relay broadcaster video. Rights holders can request removal of a directory entry by contacting the repository owner. Do not add pirated restreams, subscription-bypass links, or material that violates copyright or broadcaster terms.


## IA Offline TV Android app
A native Android app is included in this repository under `app/`:
- Automatically detects whether internet access is available.
- When online, accepts an M3U playlist URL from a broadcaster/provider the user is licensed to access and lists its channels.
- When offline, plays video files already stored on the phone through Android's document picker.
- Uses AndroidX Media3 ExoPlayer for playback.

**Important:** live television cannot work without an internet connection (unless a separate supported broadcast receiver/tuner is used). Offline mode plays previously downloaded files; it does not make live broadcasts available offline. No paid or pirated streams are bundled.

The workflow `.github/workflows/android-apk.yml` builds a debug APK and uploads it as the `IA-Offline-TV-debug-apk` artifact. After a successful run, open the repository's Actions tab, select the latest build, and download the artifact.
