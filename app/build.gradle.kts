import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val ksFile = rootProject.file("keystore.properties")
val ks = Properties().apply { if (ksFile.exists()) ksFile.inputStream().use { load(it) } }

android {
    namespace = "vn.duymoicode.handcontrol"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.duymoicode.handcontrol"
        minSdk = 26
        targetSdk = 35
        versionCode = 37
        versionName = "0.3.7"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        create("release") {
            if (ksFile.exists()) {
                storeFile = rootProject.file(ks.getProperty("storeFile"))
                storePassword = ks.getProperty("storePassword")
                keyAlias = ks.getProperty("keyAlias")
                keyPassword = ks.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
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

    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // CameraX — chỉ dùng cho prototype lấy khung hình, chưa có AI ở Phase 0
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")

    // MediaPipe Hand Landmarker — chạy offline trong máy, không cần Google Play Services
    implementation("com.google.mediapipe:tasks-vision:0.10.35")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Kính mờ thật (blur nền phía sau thẻ). 1.5.4 sửa crash "haze nodes can not draw hazeChild nodes".
    implementation("dev.chrisbanes.haze:haze:1.5.4")

    testImplementation("junit:junit:4.13.2")
}


// ---------------------------------------------------------------------------
// Nhân Rust (tuỳ chọn): nếu máy build có cargo + cargo-ndk thì tự build .so arm64
// vào app/src/main/jniLibs. Không có thì bỏ qua — app vẫn chạy bằng đường Kotlin.
// ---------------------------------------------------------------------------
val cargoExecutable: File? = listOf(
    File(System.getProperty("user.home"), ".cargo/bin/cargo")
).firstOrNull { it.exists() }

val buildRustCore = tasks.register<Exec>("buildRustCore") {
    val ndk = System.getenv("ANDROID_NDK_HOME")
        ?: "${System.getenv("ANDROID_HOME")}/ndk/27.2.12479018"
    if (cargoExecutable != null && File(ndk).exists()) {
        workingDir = rootProject.file("rust/handcontrol-core")
        environment("ANDROID_NDK_HOME", ndk)
        commandLine(
            cargoExecutable.absolutePath, "ndk",
            "-t", "arm64-v8a",
            "-o", rootProject.file("app/src/main/jniLibs").absolutePath,
            "build", "--release"
        )
    } else {
        commandLine("true")
    }
}

tasks.named("preBuild").configure { dependsOn(buildRustCore) }
