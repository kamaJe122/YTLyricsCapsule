import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystoreEnv = Properties().apply {
    val envFile = rootProject.file(".keystore.env")
    if (envFile.exists()) {
        envFile.inputStream().use { load(it) }
    }
}

fun resolveSecret(key: String): String? =
    System.getenv(key)?.takeIf { it.isNotBlank() }
        ?: keystoreEnv.getProperty(key)?.takeIf { it.isNotBlank() }

android {
    namespace = "com.ytlyricscapsule.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.ytlyricscapsule.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 5
        versionName = "1.3.1"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        val jksFile = rootProject.file("ytlyricscapsule-release.jks")
        val storePwd = resolveSecret("YTCAPSULE_STORE_PASS")
        val aliasName = resolveSecret("YTCAPSULE_KEY_ALIAS") ?: "ytcapsule"
        val keyPwd = resolveSecret("YTCAPSULE_KEY_PASS") ?: storePwd

        if (jksFile.exists() && !storePwd.isNullOrBlank()) {
            create("release") {
                storeFile = jksFile
                storePassword = storePwd
                keyAlias = aliasName
                keyPassword = keyPwd
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
