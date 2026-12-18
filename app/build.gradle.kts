import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.aboutlibraries)
}

android {
    namespace = "com.lamsa.agent"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.lamsa.mobile"
        minSdk = 30
        targetSdk = 36
        versionCode = 16
        versionName = "0.2.6"

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    val releaseKeys = Properties().apply {
        val file = File(System.getProperty("user.home"), ".lamsa/keystore.properties")
        if (file.isFile) file.inputStream().use { load(it) }
        mapOf(
            "storeFile" to "RELEASE_STORE_FILE",
            "storePassword" to "RELEASE_STORE_PASSWORD",
            "keyAlias" to "RELEASE_KEY_ALIAS",
            "keyPassword" to "RELEASE_KEY_PASSWORD",
        ).forEach { (key, env) ->
            System.getenv(env)?.takeIf { it.isNotBlank() }?.let { setProperty(key, it) }
        }
    }
    val hasReleaseKey = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all {
        !releaseKeys.getProperty(it).isNullOrBlank()
    } && file(releaseKeys.getProperty("storeFile")).isFile
    if (hasReleaseKey) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeys.getProperty("storeFile"))
                storePassword = releaseKeys.getProperty("storePassword")
                keyAlias = releaseKeys.getProperty("keyAlias")
                keyPassword = releaseKeys.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)
    implementation(libs.coil.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.aboutlibraries.compose.m3)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
