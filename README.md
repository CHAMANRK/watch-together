# Chaman Watch

Door baithe partner ya dost ke saath ek hi video dekho. Android app.

## Kya kya hota he
- Apne phone ki video file ya YouTube saath me dekho
- Play / pause dono taraf se
- Gol face circle me video call aur mic
- 6 digit room code ya share link se judo
- Abhi ek room me 2 log (1 host + 1 dost)

## Install
1. [Releases](https://github.com/CHAMANRK/watch-together/releases/latest) se APK download karo
2. APK kholo, "unknown apps install" ki ijazat maange to de do
3. Dono phone me same app daalo

## Use kaise kare
**Host (video chalane wala)**
1. **Create room** dabao
2. Menu (3 line) se code copy ya share karo
3. **+** dabao, phir Video file ya YouTube chuno

**Dost**
1. **Join room** dabao aur 6 digit code daalo (ya share link kholo)
2. "Connect ho gaya" dikhe to bas wait karo, host video chalayega

## Dikkat aaye to
- **Connect nahi hua:** internet check karo, host naya room banaye. Kuch mobile networks par connection nahi ban pata (TURN server nahi he).
- **Awaaz goonj rahi he:** earphone lagao.

## Developer ke liye
Kotlin, Media3 ExoPlayer, WebRTC (stream-webrtc-android), Firebase Auth + Realtime Database.

### Firebase setup
1. Android app add karo, package `com.chaman.watch`
2. Authentication me **Anonymous** on karo
3. Realtime Database banao aur `database.rules.json` ke rules publish karo
4. `MainActivity.kt` me `DB_URL` apne database ka rakho

### Build (GitHub Actions)
Repo ke Settings > Secrets me ye daalo:

| Secret | Kya he |
|---|---|
| `KEYSTORE_B64` | signing keystore (PKCS12, alias `chaman`) base64 me |
| `KEYSTORE_PASS` | keystore password |
| `GOOGLE_SERVICES` | `google-services.json` ka poora text |

Push karte hi APK ban ke `app-<version>` release me aa jati he. Naye release se pehle `versionName` aur `versionCode` badhao.

Koi key, keystore ya `google-services.json` repo me commit mat karo.

---
Chaman Bhai Production
