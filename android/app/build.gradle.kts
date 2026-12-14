plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.bud.ai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bud.ai"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.9.0"
    }

    // Owner's release key, from environment variables only (see documentation/RELEASE.md): no password in any file.
    val releaseKey = System.getenv("BUD_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKey != null) {
            create("owner") {
                storeFile = releaseKey
                storePassword = System.getenv("BUD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BUD_KEY_ALIAS") ?: "bud"
                keyPassword = System.getenv("BUD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The owner's key when BUD_KEYSTORE is set; otherwise the debug key (testing on your own phone only).
            signingConfig = signingConfigs.findByName("owner") ?: signingConfigs.getByName("debug")
            println("BUD release signing: " + if (releaseKey != null) "owner key" else "DEBUG key (testing only)")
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
    implementation(project(":voice"))
    implementation(project(":android-tools"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)

    testImplementation(libs.junit)
}
