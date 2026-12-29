# watch-together
Long-distance couple/friends ke liye native Android app: host ki file dusron ke phone pe stream, face circle + mic, room max 4.

## Stack
Kotlin native (WebView nahi), Media3 ExoPlayer, stream-webrtc-android, Firebase Realtime DB (abhi REST), GitHub Actions APK.

## Layout
- app/src/main/java/com/chaman/watch/MainActivity.kt (test app poora)
- YouTube.kt (WebView sync), README.md, docs/index.html (share link)
- .github/workflows/build.yml

## Rules
Hinglish, concept pehle confirm, step device test pass hone par hi aage, koi key/token code me nahi, HANDOFF har zip me update. App naam Chaman Watch, UI temporary.

## Status
- Step 1: v0.1.1 device pe pass (same WiFi + mobile data)
- v0.2: build pass; feedback: URL baar baar, video frame ratio galat
- v0.3: 2 page UI, Firebase SDK (anonymous auth + RTDB), 6 digit room code, locked rules (database.rules.json, console me publish), video frame + fullscreen. Build fix: BoM 33.7.0 (35.x ko Kotlin 2.4 chahiye), list ka naam top -> bars (View.top se takraya). Device pe pass (backup tag v0.3)
- Abhi 1 host + 1 viewer (max 4 baaki). Viewer dobara aaye to naya room banana padta he.
- Audio PCM data channel (test approach), TURN nahi.

- v0.4: naya UI (charcoal + amber #E8A23A, left aligned, join = bottom sheet, purple nahi). Video controls: host = play/pause, seek, +-10s, file badalna; dost = sirf play/pause + fullscreen. "ctrl" data channel (reliable): S:pos:dur:playing, PLAY, PAUSE, F (audio flush). Build fix: field "overlay" View.overlay se takraya, naam controlPanel. Device pe pass (backup tag v0.4)
- v0.5: video call 1:1. Gol face circles (Bubble = TextureView+EglRenderer), movie ke bahar dock (seedha neeche, tedha side), drag ho sakte. Mic/cam button control bar me, default band, permission pehli baar dabane par. Tracks offer me pehle se: video[0]=movie, video[1]=camera; CAM:0/1 ctrl channel par. Echo: earphone behtar. Icon sirf play. Build + device test PENDING

- v0.7: (0.5 release bina call ke bani thi, isliye call 0.6 me gaya; uska test isi version me). Home par top bar sirf naam, hints hataye; room page par status + 3-line menu (code, copy, video badlo); host ko video se pehle gol (+); dost video aane tak waiting screen (mic/cam wahin); connection room bante hi, player file chunne par; update popup app style. Device pe pass (backup tag v0.7)
- v0.8: menu me volume slider (Movie 0-200, >100 LoudnessEnhancer; Dost 0-100, default 60), mic auto gain band; Copy/Share split; share link docs/index.html (GitHub Pages) -> chamanwatch://join?room=code, app na ho to latest release APK. Device pe pass (backup tag v0.8)
- v0.9: YouTube (YouTube.kt, system WebView). Host browse kare; har 500ms {url,time,paused,ad} "Y:" ctrl message; dost wahi video load karke sync (>2s drift par seek), uska page touch band, play/pause button se. Source chooser: Video file / YouTube. Agla: Instagram reels (v0.11). Device pe pass (backup tag v0.9)
- v0.10: dost ki screen pe connect hote hi spinner band, text "✓ Connect ho gaya / Partner ke video chalane ka wait karo"; ruka/fail par bhi spinner band + saaf text. README.md add. Users English nahi jaante, user-facing text aasaan Hinglish. Device pe pass (backup tag v0.10)
- v0.11: intro (Welcome.kt, 3 page, typewriter + vibration + sound), pehli baar apne aap; home aur room menu me "Version x" dabane par dobara. Welcome text me version. Credit: Made by Najeef / Requested by Ashraf. v0.11 device pe pass.
- v0.11.1: fix, "Version x" par sirf text tap hota hai (poori line nahi). Device test PENDING. Reels ab iske baad.

## Setup
- App id com.chaman.watch, repo CHAMANRK/watch-together (update check ke liye public)
- Release tag app-X.Y (CI banata he); backup tag vX.Y (manual). versionName/versionCode har release me badhao.

## Baaki
2 Room create/join max 4, auth + rules | 3 play/pause/seek | 4 face circle + mic (echo) | 5 reels (in-app browser)
