plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.dnyr.ai"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.dnyr.ai"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "1.8.1"

        val postHogProjectToken = (findProperty("posthog.projectToken") as String?)?.trim().orEmpty()
        val postHogHost = (findProperty("posthog.host") as String?)?.trim().orEmpty()
        buildConfigField("String", "POSTHOG_PROJECT_TOKEN", "\"$postHogProjectToken\"")
        buildConfigField("String", "POSTHOG_HOST", "\"$postHogHost\"")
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

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.posthog:posthog-android:4.+")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
