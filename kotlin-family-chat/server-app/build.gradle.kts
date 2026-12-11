plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

fun escapeBuildConfig(raw: String): String {
    return raw.replace("\\", "\\\\").replace("\"", "\\\"")
}

android {
    namespace = "com.familychat.server"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.familychat.server"
        minSdk = 26
        targetSdk = 35
        val resolvedVersionCode = providers.gradleProperty("APP_VERSION_CODE")
            .orElse(providers.environmentVariable("APP_VERSION_CODE"))
            .orNull?.trim()?.toIntOrNull() ?: 4
        val resolvedVersionName = providers.gradleProperty("APP_VERSION_NAME")
            .orElse(providers.environmentVariable("APP_VERSION_NAME"))
            .getOrElse("1.3.0")
            .ifBlank { "1.3.0" }
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        val managerUrl = providers.gradleProperty("MANAGEMENT_PORTAL_URL")
            .orElse(providers.environmentVariable("MANAGEMENT_PORTAL_URL"))
            .getOrElse("https://v0v0.cc.cd")
            .ifBlank { "https://v0v0.cc.cd" }
        buildConfigField("String", "MANAGEMENT_PORTAL_URL", "\"${escapeBuildConfig(managerUrl)}\"")

        ndk {
            abiFilters += listOf("arm64-v8a")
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
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += listOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/*.SF",
                "META-INF/*.DSA",
                "META-INF/*.RSA",
                "META-INF/*.kotlin_module"
            )
        }
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    // Ktor Embedded Netty Server
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.slf4j.android)

    // Room SQLite Persistence
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Admin-only Offline AI & OCR (ML Kit Chinese OCR + MediaPipe GenAI)
    implementation(libs.mediapipe.tasks.genai)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.chinese)

    debugImplementation(libs.androidx.ui.tooling)
}
