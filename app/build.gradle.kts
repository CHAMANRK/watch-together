plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("com.google.gms.google-services") }
android {
    namespace = "com.chaman.watch"
    compileSdk = 34
    defaultConfig { applicationId = "com.chaman.watch"; minSdk = 24; targetSdk = 34; versionCode = 3; versionName = "0.2" }
    signingConfigs { create("release") {
        storeFile = rootProject.file("chaman.jks"); storeType = "PKCS12"; keyAlias = "chaman"
        storePassword = System.getenv("KEYSTORE_PASS"); keyPassword = System.getenv("KEYSTORE_PASS")
    } }
    buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("release") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
}
