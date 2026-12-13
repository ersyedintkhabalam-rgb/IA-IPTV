# IA-IPTV

**IA TECHNOLOGY IPTV** is a simple web-based player for organizing and playing authorized public TV streams.

## Project files

- `index.html` — responsive IA IPTV web player with channel search and HLS playback support.
- `index.m3u` — main M3U playlist. Add only authorized stream URLs.
- `channels/README.md` — playlist format instructions.

## Run locally

Serve this repository folder with any local static web server, then open the local address in a browser. The player fetches `index.m3u`; opening the HTML directly as a `file://` URL may prevent playlist loading.

## Add channels

Edit `index.m3u` and add entries in this format:

```m3u
#EXTINF:-1 tvg-name="Channel Name" group-title="News",Channel Name
https://your-authorized-stream.example/live/channel.m3u8
```

The example address is a placeholder, not a working channel. The starter playlist currently contains no verified live channel streams.

## Legal and safety notice

Use only streams that you own or are explicitly authorized to view and redistribute. Do not add pirated restreams, subscription-bypass links, or streams that violate broadcaster terms, copyright, or regional laws. Stream availability and playback depend on the broadcaster, format, CORS policy, and region.

## Status

- [x] Initial web player interface
- [x] M3U playlist loader and channel search
- [x] HLS playback integration
- [ ] Add and verify authorized channel streams
- [ ] Test playback on desktop and mobile
- [ ] Configure GitHub Pages or another hosting provider
