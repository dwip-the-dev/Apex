plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val signingFile = System.getenv("KEYSTORE_FILE")

// Provided via local gradle.properties or CI environment (GitHub secret).
// Never hardcode the key in source control.
val pexelsApiKey = providers.gradleProperty("PEXELS_API_KEY").orNull
    ?: System.getenv("PEXELS_API_KEY")
    ?: ""

// Escape for embedding in the generated Java string literal for BuildConfig
// (buildConfigField below wraps this in quotes). Backslash must be escaped
// first/independently; also escape quote, dollar and control whitespace so a
// key containing any of them cannot break out of the literal or the template.
val pexelsApiKeyEscaped = buildString(pexelsApiKey.length) {
    for (ch in pexelsApiKey) {
        when (ch) {
            '\\', '"', '$' -> {
                append('\\')
                append(ch)
            }
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(ch)
        }
    }
}

val committedSigningFile = file("signing.p12")
val hasCommittedSigning = committedSigningFile.exists() &&
    !System.getenv("KEYSTORE_PASSWORD").isNullOrBlank()

if (signingFile.isNullOrBlank() && !hasCommittedSigning) {
    println(
        "WARNING: no signing keystore is configured (KEYSTORE_FILE unset and " +
            "committed app/signing.p12 has no KEYSTORE_PASSWORD); builds will use " +
            "ephemeral debug signing. Set KEYSTORE_PASSWORD/KEY_PASSWORD secrets " +
            "(recommended) or KEYSTORE_FILE/KEY_ALIAS env vars for stable signing."
    )
}

android {
    namespace = "com.apex.browser"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.apex.browser"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-beta"
        buildConfigField("String", "PEXELS_API_KEY", "\"$pexelsApiKeyEscaped\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true

        // GeckoView ships prebuilt native libraries for these ABIs.
        ndk {
            abiFilters.addAll(listOf("arm64-v8a", "x86_64"))
        }
    }

    signingConfigs {
        if (!signingFile.isNullOrBlank()) {
            create("releaseKey") {
                storeFile = file(signingFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "dwip"
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
        // Owner keystore (committed app/signing.p12, PKCS12, alias "dwip").
        // Passwords come ONLY from CI env secrets (KEYSTORE_PASSWORD /
        // KEY_PASSWORD) — never commit them. Until those secrets are set,
        // builds fall back to AGP's ephemeral debug signing.
        create("appKey") {
            storeFile = file("signing.p12")
            storeType = "PKCS12"
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "dwip"
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }

    buildTypes {
        getByName("debug") {
            isDebuggable = true
            isMinifyEnabled = false
            isShrinkResources = false
            if (!System.getenv("KEYSTORE_PASSWORD").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("appKey")
            }
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (!signingFile.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("releaseKey")
            } else if (!System.getenv("KEYSTORE_PASSWORD").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("appKey")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.webkit)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    debugImplementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    debugImplementation(libs.androidx.ui.tooling)

    // Kept: themes.xml Theme.Material3.* parents come from this AAR.
    implementation(libs.androidx.material)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.geckoview)

    implementation(libs.liquid.glass)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Real org.json for JVM unit tests (android.jar stubs throw "Stub!").
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.tooling)
}
