plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "org.crazyromteam.maetplayer"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "org.crazyromteam.maetplayer"
        minSdk = 21
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        externalNativeBuild {
            cmake {
                abiFilters += listOf("armeabi-v7a", "arm64-v8a")
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

    val releaseKeystorePath = providers.environmentVariable("RELEASE_KEYSTORE_PATH").orNull
    signingConfigs {
        if (releaseKeystorePath != null) {
            create("crazyromRelease") {
                storeFile = file(releaseKeystorePath)
                storePassword = providers.environmentVariable("RELEASE_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        release {
            if (releaseKeystorePath != null) {
                signingConfig = signingConfigs.getByName("crazyromRelease")
            }
            // R8 traces used classes and resources, including SESL widgets and their assets.
            // Keep debug builds unshrunk for fast builds and straightforward debugging.
            isMinifyEnabled = true
            isShrinkResources = true
            // Publish symbols separately in debug.7z; APK native libraries stay stripped.
            ndk {
                debugSymbolLevel = "FULL"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation(libs.oneui.icons)
    implementation(libs.oneui.design) {
        // The app uses One UI chrome and the color picker, but no QR/camera features.
        // Exclude their SDKs as well as their manifest-registered services/providers;
        // R8 removes the unused One UI QR wrappers from release builds.
        exclude(group = "androidx.camera")
        exclude(group = "com.google.android.gms", module = "play-services-mlkit-barcode-scanning")
        exclude(group = "com.google.mlkit", module = "barcode-scanning-common")
        exclude(group = "com.google.zxing", module = "core")
    }
    implementation(libs.constraintlayout)
    testImplementation(libs.junit)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}

// SESL supplies the AndroidX/Material implementations through oneui-design.
// Their upstream equivalents have the same classes and must not enter the APK.
// Keep androidx.appcompat:appcompat-resources: SESL reuses its drawable helpers.
configurations.configureEach {
    listOf(
        "androidx.appcompat" to "appcompat",
        "androidx.core" to "core",
        "androidx.core" to "core-ktx",
        "androidx.customview" to "customview",
        "androidx.coordinatorlayout" to "coordinatorlayout",
        "androidx.drawerlayout" to "drawerlayout",
        "androidx.fragment" to "fragment",
        "androidx.fragment" to "fragment-ktx",
        "androidx.preference" to "preference",
        "androidx.recyclerview" to "recyclerview",
        "androidx.slidingpanelayout" to "slidingpanelayout",
        "androidx.swiperefreshlayout" to "swiperefreshlayout",
        "androidx.viewpager" to "viewpager",
        "androidx.viewpager2" to "viewpager2",
        "com.google.android.material" to "material"
    ).forEach { (group, module) -> exclude(group = group, module = module) }
}
