plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

// BUD Tools: the tool registry, the validation/permission layer (executor) and the Android tools.
// No UI. The language model (later) and the rule planner (now) only produce ToolCall requests.
android {
    namespace = "com.bud.ai.tools"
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
