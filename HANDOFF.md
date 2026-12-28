# watch-together
Long-distance couple/friends ke liye native Android app: host ki file dusron ke phone pe stream, face circle + mic, room max 4.

## Stack
Kotlin native (WebView nahi), Media3 ExoPlayer, stream-webrtc-android, Firebase Realtime DB (abhi REST), GitHub Actions APK.

## Layout
- app/src/main/java/com/chaman/watch/MainActivity.kt (test app poora)
- .github/workflows/build.yml

## Rules
Hinglish, concept pehle confirm, step device test pass hone par hi aage, koi key/token code me nahi, HANDOFF har zip me update. App name/UI abhi temporary.

## Status
- Step 1 (1 host, 1 viewer, video + file audio): v0.1 build fail (AudioTrack naam org.webrtc se takraya), v0.1.1 me fix; build + device test PENDING
- Video: WebRTC track. Audio: PCM mono data channel par (test approach). STUN only, TURN nahi.
- DB rules abhi test ke liye rooms/ open hain; Step 2 me lock karne hain.

## Baaki
2 Room create/join max 4, auth + rules | 3 play/pause/seek | 4 face circle + mic (echo) | 5 reels (in-app browser)
