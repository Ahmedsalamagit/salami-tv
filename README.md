# Salama TV

A clean, Netflix/HBO-style IPTV app for Google TV / Android TV that plugs straight into your **Xtream Codes** account. No extra subscription, no ads, no "premium" upsell.

## What's in it

- **Home**: Continue Watching, My List, favorite and recent channels, new movies, new episodes, top rated. A big spotlight up top shows the backdrop, rating, runtime and plot of whatever you're focused on.
- **Live TV**: three-pane guide (categories → channels → now/next with progress bar). Hold OK on a channel to favorite it.
- **Movies / Shows**: one row per provider category, sorted newest first, with poster art.
- **Details pages**: backdrop, cast, director, Resume / Start over, My List. Shows have a season picker and episode cards with thumbnails and watch progress.
- **Search** across channels, movies and shows.
- **Player** (Media3/ExoPlayer):
  - Auto-reconnects when a stream drops (backoff, forever for live; 8 tries for VOD)
  - Live: Up/Down or CH+/CH− to change channel, OK for channel info
  - VOD: Left/Right skip 10s, resumes where you left off, next episode starts automatically
  - Audio track and subtitle picker in the controls
- **Speed and reliability**: catalogs are downloaded once and cached on disk for 12h, so the app opens instantly. If your provider is down, the last good copy is used. Lists are stream-parsed so huge catalogs (50k+ titles) don't crash low-memory TVs. Messy panel JSON (strings vs numbers, `[]` vs `{}`, missing fields) is handled.

## Remote cheat-sheet

| Where | Key | Action |
|---|---|---|
| Anywhere | Back | Content → menu → Home → exit |
| Cards / channels | Hold OK (or Menu) | Add/remove My List / Favorites (on Continue Watching: remove) |
| Live player | Up / Down, CH+ / CH− | Previous / next channel |
| Live player | OK | Show channel info |
| Movie player | Left / Right | −10s / +10s |
| Any player | OK on an error | Retry now |

## Install the latest build (fastest)

On the TV, open the **Downloader** app and enter code **9642729**
(or the link `https://github.com/Ahmedsalamagit/salami-tv/releases/latest/download/app-release.apk`).
It always points to the newest build.

## Build it — option 1: GitHub builds it for you (no Android Studio)

1. Push this folder to a **private** GitHub repo (the signing key is in `app/salama.keystore`).
2. Open the repo's **Actions** tab. The *Build APK* workflow runs on every push (or press *Run workflow*).
3. When it goes green, download the **SalamaTV-apk** artifact (a zip with the `.apk` inside).

## Build it — option 2: Android Studio

1. Open the `salami-tv` folder in Android Studio (Ladybug or newer). Let Gradle sync.
2. Build → Build App Bundle(s)/APK(s) → Build APK(s). Or press Run with the TV connected over ADB (below).

## Install on Google TV

**Easiest (no computer):**
1. On the TV: Settings → System → About → click *Android TV OS build* 7 times to enable Developer options.
2. Install **Downloader** (by AFTVnews) or **Send Files to TV** from the Play Store.
3. Settings → Apps → Security & restrictions → Unknown sources → allow that app.
4. Get the `.apk` onto the TV (Downloader can open a direct link; Send Files to TV pushes it from your phone) and open it to install.

**With a computer (ADB):**
1. Developer options → turn on *Network debugging* (or *USB debugging*). Note the TV's IP.
2. `adb connect <TV_IP>:5555` then accept the prompt on the TV.
3. `adb install -r app-release.apk`

Updates install over the top because every build is signed with the same key.

## Sign in

**From your phone:** the sign-in screen shows a QR code. Scan it with your iPhone camera, enter your details on the page that opens, and tap *Sign in on TV*. Phone and TV need to be on the same Wi-Fi; the details go straight to the TV and nowhere else.

**On the TV:** enter your server (e.g. `http://line.example.com:8080`), username and password. You can also paste your full M3U link (`.../get.php?username=...&password=...`) into the server box and it fills in the rest. Tip: the Google TV app on your phone works as a keyboard.

## Tuning

Settings has:
- **Live stream format**: MPEG-TS (default, best for most providers) or HLS. Switch if channels stutter or won't start.
- **User-Agent**: some providers only allow specific players. If streams are refused, set the one your provider recommends.
- **Refresh channels & library**: forces a fresh download.

## Project layout

```
app/src/main/java/com/salama/tv/
  data/      XtreamRepository (API, disk cache), JsonParsing (lenient streaming parser), Prefs (DataStore), models
  ui/        MainScreen (side menu), browse/ (spotlight + rows), live/, detail/, screens/ (home, search, settings, login)
  player/    PlayerActivity (Media3, reconnect logic, zapping), overlay, Playback helpers
```

Stack: Kotlin, Jetpack Compose, Media3 ExoPlayer + OkHttp, Coil, kotlinx.serialization, DataStore. minSdk 23, targetSdk 35.
