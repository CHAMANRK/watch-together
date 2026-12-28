plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.chaman.watch"
    compileSdk = 34
    defaultConfig { applicationId = "com.chaman.watch"; minSdk = 24; targetSdk = 34; versionCode = 2; versionName = "0.1.1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
}
