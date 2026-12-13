plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

// BUD Voice: speech recognition and speech synthesis. No UI and no app logic.
android {
    namespace = "com.bud.ai.voice"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
