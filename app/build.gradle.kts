plugins {
    id("com.android.application") version "8.13.2"
    id("org.jetbrains.kotlin.android") version "2.3.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
}

// Public OAuth identifiers only. An APK cannot keep a client secret.
val oauthDomain = providers.environmentVariable("INTERVAL_OAUTH_HOST").orNull.orEmpty().trim().lowercase()
require(oauthDomain.isEmpty() || oauthDomain.matches(Regex("""[a-z0-9][a-z0-9.-]*\.[a-z]{2,}"""))) {
    "INTERVAL_OAUTH_HOST must be a hostname without a scheme, port or path"
}
val oauthScheme = if (oauthDomain.isNotEmpty()) "https" else
    if (System.getenv("INTERVAL_PREVIEW_KEYSTORE").isNullOrBlank()) "com.chandradev.interval.dev"
    else "com.chandradev.interval.preview"
val oauthHost = oauthDomain.ifEmpty { "login" }
val clientIds = listOf("TRAKT_CLIENT_ID", "SIMKL_CLIENT_ID", "MDBLIST_CLIENT_ID").associateWith { name ->
    providers.environmentVariable(name).orNull.orEmpty().trim().also {
        require(it.isEmpty() || it.matches(Regex("[A-Za-z0-9._~-]{4,256}"))) { "Invalid public ID in $name" }
    }
}

android {
    namespace = "com.chandradev.interval"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.chandradev.interval"
        minSdk = 26
        targetSdk = 35
        versionCode = 18
        versionName = "0.11.0"
        manifestPlaceholders["appLabel"] = "Interval"
        manifestPlaceholders["oauthScheme"] = oauthScheme
        manifestPlaceholders["oauthHost"] = oauthHost
        manifestPlaceholders["verifyOAuth"] = oauthDomain.isNotEmpty().toString()
        buildConfigField("String", "OAUTH_BASE", "\"$oauthScheme://$oauthHost/oauth\"")
        clientIds.forEach { (name, id) -> buildConfigField("String", name, "\"$id\"") }
    }
    val previewKeystore = System.getenv("INTERVAL_PREVIEW_KEYSTORE")
    if (!previewKeystore.isNullOrBlank()) {
        signingConfigs.getByName("debug") {
            storeFile = file(previewKeystore)
            storeType = "PKCS12"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
        // Let the installer extract native libraries instead of mapping them from the APK.
        packaging.jniLibs.useLegacyPackaging = true
    }
    buildTypes.getByName("debug") {
        // Keep preview updates separate from older builds with one-off signing keys.
        val preview = !previewKeystore.isNullOrBlank()
        isDebuggable = !preview
        applicationIdSuffix = if (preview) ".preview" else ".dev"
        manifestPlaceholders["appLabel"] = if (preview) "Interval Preview" else "Interval Dev"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }

dependencies {
    implementation(files("libs/quickjs-kt-android-1.0.5-nuvio.aar"))
    implementation("org.jsoup:jsoup:1.18.3")
    implementation(files("libs/nuvio-libass-release.aar"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.github.abdallahmehiz:mpv-android-lib:0.1.12")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.media3:media3-datasource-okhttp:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.6.1")
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
