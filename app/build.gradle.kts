import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.tux.assistant"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.tux.assistant"
        minSdk = 29
        targetSdk = 36
        versionCode = 6
        versionName = "0.6.0"
        ndk {
            // The llama.cpp runtime of the model SDK ships arm64 only.
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The model can travel inside the APK. Put the GGUF in `model/` before the
    // build and the app uses it without downloading anything. Without the file,
    // the app downloads the model on first run as before.
    val modeloLocal = rootProject.file("model/Qwen3-1.7B-Q4_K_M.gguf")
    defaultConfig {
        buildConfigField("boolean", "MODELO_EMPAQUETADO", modeloLocal.exists().toString())
    }

    androidResources {
        // The GGUF is random data: compressing it wastes time and can break big files.
        noCompress += "gguf"
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(rootProject.file("model"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    // The release key is never committed. Put it in keystore.properties or in
    // the environment variables TUX_KEYSTORE, TUX_KEYSTORE_PASSWORD, TUX_KEY_ALIAS,
    // TUX_KEY_PASSWORD. Without a key the release build stays unsigned.
    val keyProps = Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.exists()) file.inputStream().use { load(it) }
    }
    fun keyValue(name: String, env: String): String? =
        keyProps.getProperty(name) ?: System.getenv(env)

    signingConfigs {
        create("release") {
            val path = keyValue("storeFile", "TUX_KEYSTORE")
            if (path != null) {
                storeFile = rootProject.file(path)
                storePassword = keyValue("storePassword", "TUX_KEYSTORE_PASSWORD")
                keyAlias = keyValue("keyAlias", "TUX_KEY_ALIAS")
                keyPassword = keyValue("keyPassword", "TUX_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keyValue("storeFile", "TUX_KEYSTORE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
        )
    }
}

dependencies {
    implementation(platform("io.github.whyisitworking:llamabro-bom:2.5.0-alpha"))
    implementation("io.github.whyisitworking:llamabro")
    implementation("io.github.whyisitworking:llamabro-hub")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
