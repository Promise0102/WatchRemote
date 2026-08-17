plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.watchremote.watch"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.watchremote.watch"
        // OPPO Watch 4 Pro 为 ColorOS Watch（Android 11），minSdk 30 覆盖
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    // ABI 拆分：一次构建同时产出 32 位（armeabi-v7a）与 64 位（arm64-v8a）独立 APK
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")

    // Compose 基础
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Miuix（MIUI/HyperOS 风格 Compose 组件库，0.2.9 与 Kotlin 2.0.21 完全兼容）
    implementation("top.yukonga.miuix.kmp:miuix:0.2.9")
}
