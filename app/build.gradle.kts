plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.worddrill.app"
    compileSdk = 36

    // Disabled by default in source builds and independent forks.
    val inbox = providers.environmentVariable("WORDDRILL_SUMMARY_URL").orNull.orEmpty()
    require(inbox.isEmpty() || Regex("https://[a-z0-9-]+[.]supabase[.]co/functions/v1/[a-zA-Z0-9_-]+").matches(inbox))
    defaultConfig {
        buildConfigField("String", "SUMMARY_URL", "\"" + inbox + "\"")
        applicationId = "io.github.liuminxin45.worddrill.summary"
        minSdk = 24
        targetSdk = 36
        versionCode = 215
        versionName = "3.1.0-summary"

        // The upstream update feed distributes a different application ID.
        buildConfigField("String", "UPDATE_URL", "\"\"")

        buildConfigField(
            "String",
            "TTS_ENGINE_MANIFEST",
            "\"https://gitee.com/MTeaCase/worddrilltts/raw/main/tts-engine.json,https://worddrill-update.pages.dev/tts-engine.json,https://raw.githubusercontent.com/MTeaCase/worddrilltts/main/tts-engine.json\"",
        )

        buildConfigField(
            "String",
            "SMART_PARSE_URL",
            "\"https://api.zzlltt.xyz/api/smart-parse,https://worddrill-ai.netlify.app/api/smart-parse\"",
        )
    }

    // Use the standard per-runner debug key. Release signing is done only in Actions.
    buildTypes {
        create("focus") {
            // Small, signed preview, including all device ABIs. No release secrets in CI.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            matchingFallbacks += listOf("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            ndk {
                // 仅保留 arm64-v8a，裁剪 x86/x86_64/armeabi-v7a 等多余原生库
                abiFilters += listOf("arm64-v8a")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    androidResources { noCompress += "wdr" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.all { it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.navigation:navigation-compose:2.9.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
