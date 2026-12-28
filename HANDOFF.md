# watch-together
Long-distance couple/friends ke liye native Android app: host ki file dusron ke phone pe stream, face circle + mic, room max 4.

## Stack
Kotlin native (WebView nahi), Media3 ExoPlayer, stream-webrtc-android, Firebase Realtime DB (abhi REST), GitHub Actions APK.

## Layout
- app/src/main/java/com/chaman/watch/MainActivity.kt (test app poora)
- .github/workflows/build.yml

## Rules
Hinglish, concept pehle confirm, step device test pass hone par hi aage, koi key/token code me nahi, HANDOFF har zip me update. App naam Chaman Watch, UI temporary.

## Status
- Step 1 (video + file audio): v0.1.1 device pe pass (same WiFi + mobile data)
- v0.2: release signing (secrets KEYSTORE_B64, KEYSTORE_PASS, GOOGLE_SERVICES), Firebase plugin + BoM, update check, logo. Build + device test PENDING
- Audio: PCM mono data channel (test approach). STUN only, TURN nahi.
- DB rules abhi rooms/ open; Step 2 me sabse pehle lock.

## Setup
- App id com.chaman.watch, repo CHAMANRK/watch-together (update check ke liye public)
- Release tag app-X.Y (CI banata he); backup tag vX.Y (manual). versionName/versionCode har release me badhao.

## Baaki
2 Room create/join max 4, auth + rules | 3 play/pause/seek | 4 face circle + mic (echo) | 5 reels (in-app browser)
