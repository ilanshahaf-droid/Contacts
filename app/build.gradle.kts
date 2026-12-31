plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ilan.contacts"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ilan.contacts"
        minSdk = 26
        targetSdk = 34
        versionCode = 34
        versionName = "2.6.2"
    }

    // Fixed keystore so every CI build has the same signature (updates install over the old version)
    signingConfigs {
        getByName("debug") {
            // private signing key, given by the CI from GitHub secrets (never stored in the repository).
            // Without it (local builds) Android's own per-computer debug key is used.
            System.getenv("ILAN_KEYSTORE")?.let { ks ->
                storeFile = file(ks)
                storePassword = System.getenv("ILAN_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ILAN_KEY_ALIAS") ?: "ilanapps"
                keyPassword = System.getenv("ILAN_KEYSTORE_PASSWORD")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    // screenshot check of the keypad (runs only in the "Keypad screenshot" workflow)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
