plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "org.sonora.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.sonora.android"
        val endpoint = providers.gradleProperty("SONORA_API_BASE_URL").orNull.orEmpty()
        require(endpoint.isEmpty() || endpoint.matches(Regex("https://[A-Za-z0-9.-]+(:[0-9]+)?/?"))) {
            "SONORA_API_BASE_URL must be an HTTPS origin"
        }
        buildConfigField("String", "SONORA_API_BASE_URL", "\"$endpoint\"")
        minSdk = 29
        targetSdk = 35
        versionCode = providers.gradleProperty("sonoraVersionCode").orNull?.toInt() ?: 5
        versionName = providers.gradleProperty("sonoraVersionName").orNull ?: "0.1.4-repo"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets.getByName("main") {
        java.srcDir(layout.buildDirectory.dir("generated/mornye/kotlin"))
        jniLibs.srcDir(layout.buildDirectory.dir("generated/mornye/jniLibs"))
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

val buildMornyeAndroidBridge = tasks.register<Exec>("buildMornyeAndroidBridge") {
    workingDir(rootProject.projectDir.parentFile)
    commandLine("bash", rootProject.file("../scripts/build_mornye_android_bridge.sh").absolutePath)
    environment(
        "ANDROID_NDK_HOME",
        System.getenv("ANDROID_NDK_HOME")
            ?: android.sdkDirectory.resolve("ndk/27.2.12479018").absolutePath,
    )
    inputs.files(fileTree(rootProject.file("../crates/mornye-android-bridge")) {
        include("**/*.rs", "**/*.toml")
    }, fileTree(rootProject.file("../crates/music/src")) {
        include("mornye_*.rs", "lib.rs")
    }, rootProject.file("../Cargo.toml"), rootProject.file("../Cargo.lock"),
        rootProject.file("../scripts/build_mornye_android_bridge.sh"))
    outputs.dir(layout.buildDirectory.dir("generated/mornye"))
}

tasks.named("preBuild").configure { dependsOn(buildMornyeAndroidBridge) }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("dev.chrisbanes.haze:haze:1.6.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-datasource:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.5.1")
    implementation("dev.brahmkshatriya.echo:common:1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:5.1.0")
    implementation("io.ktor:ktor-client-cio:3.1.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("net.java.dev.jna:jna:5.13.0@aar")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
