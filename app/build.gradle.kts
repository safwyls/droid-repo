plugins {
    id("org.jetbrains.kotlinx.kover") version "0.9.11"
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.droidremote"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.droidremote"
        minSdk = 31
        targetSdk = 36
        versionCode = 19
        versionName = "0.13.0-poc"
    }

    // Release signing comes from the environment (CI decodes the KEYSTORE_BASE64 secret to a file).
    // Without it, release builds fall back to the debug key so local builds still install.
    val releaseKeystore = System.getenv("DROID_REPO_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.maxHeapSize = "2g" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // Renders owner-supplied part art (Workshop -> Part art)
    implementation("com.caverock:androidsvg-aar:1.4")

    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM unit tests (android.jar only ships stubs).
    testImplementation("org.json:json:20261213")
    // View model and screens run on the JVM under Robolectric (SDK pinned in robolectric.properties).
    testImplementation("org.robolectric:robolectric:4.18.1") {
        // native graphics/SQLite libraries; these tests run in the legacy modes (robolectric.properties)
        exclude(group = "org.robolectric", module = "nativeruntime-dist-compat")
    }
    testImplementation("io.mockk:mockk:1.14.13")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Coverage: ./gradlew koverHtmlReportDebug for the report; CI fails below 80% of lines.
kover {
    reports {
        verify {
            rule {
                minBound(80)
            }
        }
    }
}
