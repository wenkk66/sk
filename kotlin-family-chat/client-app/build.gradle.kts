plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun escapeBuildConfig(raw: String): String {
    return raw.replace("\\", "\\\\").replace("\"", "\\\"")
}

android {
    namespace = "com.familychat.client"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.familychat.client"
        minSdk = 26
        targetSdk = 35
        val resolvedVersionCode = providers.gradleProperty("APP_VERSION_CODE")
            .orElse(providers.environmentVariable("APP_VERSION_CODE"))
            .orNull?.trim()?.toIntOrNull() ?: 3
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
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)

    // Ktor Client (OkHttp + WebSockets + JSON)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.websockets)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)

    debugImplementation(libs.androidx.ui.tooling)
}
