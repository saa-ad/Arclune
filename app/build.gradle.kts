import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

android {
    namespace = "com.arclune"
    compileSdk = 35

    val localProperties = Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use { load(it) }
    }
    val jamendoClientId =
        (localProperties.getProperty("jamendoClientId")?.trim()?.takeIf { it.isNotBlank() })
            ?: "YOUR_JAMENDO_CLIENT_ID"
    val openverseClientId =
        (localProperties.getProperty("openverseClientId")?.trim()?.takeIf { it.isNotBlank() })
            ?: ""
    val openverseClientSecret =
        (localProperties.getProperty("openverseClientSecret")?.trim()?.takeIf { it.isNotBlank() })
            ?: ""

    defaultConfig {
        // Redesign branch identity: installs alongside stable (com.arclune).
        // Namespace (source/build) is intentionally left as com.arclune.
        applicationId = "com.arclune.redesigned"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"
        buildConfigField("String", "JAMENDO_CLIENT_ID", "\"$jamendoClientId\"")
        buildConfigField("String", "OPENVERSE_CLIENT_ID", "\"$openverseClientId\"")
        buildConfigField("String", "OPENVERSE_CLIENT_SECRET", "\"$openverseClientSecret\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    val releaseStoreFilePath =
        System.getenv("ARCLUNE_RELEASE_STORE_FILE")
            ?: localProperties.getProperty("releaseStoreFile")
    val releaseStorePassword =
        System.getenv("ARCLUNE_RELEASE_STORE_PASSWORD")
            ?: localProperties.getProperty("releaseStorePassword")
    val releaseKeyAlias =
        System.getenv("ARCLUNE_RELEASE_KEY_ALIAS")
            ?: localProperties.getProperty("releaseKeyAlias")
    val releaseKeyPassword =
        System.getenv("ARCLUNE_RELEASE_KEY_PASSWORD")
            ?: localProperties.getProperty("releaseKeyPassword")

    signingConfigs {
        create("release") {
            val storePath = releaseStoreFilePath?.trim()
            val resolvedStoreFile = storePath?.let { path ->
                val f = file(path)
                if (f.exists()) f else rootProject.file(path)
            }
            if (resolvedStoreFile != null && resolvedStoreFile.exists() &&
                !releaseStorePassword.isNullOrBlank() &&
                !releaseKeyAlias.isNullOrBlank() &&
                !releaseKeyPassword.isNullOrBlank()
            ) {
                storeFile = resolvedStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isMinifyEnabled = false
            // No applicationIdSuffix: the debug APK must install as
            // com.arclune.redesigned exactly (side-by-side with stable).
        }
        create("benchmark") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += listOf("debug")
        }
    }

    gradle.taskGraph.whenReady {
        val isReleaseBuild = allTasks.any { task ->
            task.name.contains("Release", ignoreCase = true) &&
                (task.name.startsWith("assemble") || task.name.startsWith("package") || task.name.startsWith("bundle"))
        }
        if (isReleaseBuild) {
            val releaseConfig = signingConfigs.getByName("release")
            if (releaseConfig.storeFile == null || !releaseConfig.storeFile!!.exists() ||
                releaseConfig.storePassword.isNullOrBlank() ||
                releaseConfig.keyAlias.isNullOrBlank() ||
                releaseConfig.keyPassword.isNullOrBlank()
            ) {
                throw GradleException(
                    "Release signing credentials missing or incomplete. " +
                        "Configure ARCLUNE_RELEASE_STORE_FILE, ARCLUNE_RELEASE_STORE_PASSWORD, " +
                        "ARCLUNE_RELEASE_KEY_ALIAS, ARCLUNE_RELEASE_KEY_PASSWORD via environment variables " +
                        "or releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword in local.properties."
                )
            }
        }
    }


    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    // Core Android & Lifecycle
    implementation("androidx.core:core-ktx:1.13.1")
    // Cold-start window control: neutralizes the Android 12+ system splash icon
    // (which otherwise centers the launcher logo until the first frame).
    // No branding, no delay — exit happens on first Compose frame.
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Compose BOM
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")

    // Navigation
    implementation("androidx.navigation:navigation-compose:2.8.4")

    // Coil Image Loading (Local artwork)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // AndroidX Media3 (Playback & MediaSession)
    val media3Version = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Hilt Dependency Injection
    implementation("com.google.dagger:hilt-android:2.51.1")
    kapt("com.google.dagger:hilt-compiler:2.51.1")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // Room - Personal Library (Phase 7)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // WorkManager - Authorized Downloads (Phase 9)
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("androidx.hilt:hilt-work:1.2.0")
    kapt("androidx.hilt:hilt-compiler:1.2.0")

    // Networking - Online Discovery (Phase 8)
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.google.code.gson:gson:2.10.1")
    implementation("org.jsoup:jsoup:1.18.3")

    // Unit Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.google.truth:truth:1.4.4")
    testImplementation("org.mockito:mockito-core:5.14.2")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.4.0")
    testImplementation("androidx.room:room-testing:2.6.1")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.arch.core:core-testing:2.2.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("androidx.work:work-testing:2.9.0")

    // Android Testing
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")

    // Debug tooling
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

tasks.register("syncCuratedPlaylists") {
    description = "Syncs curated playlists from the Web application single source of truth into Android assets"
    doLast {
        try {
            project.exec {
                workingDir = rootDir
                val nodeBin = listOf("/usr/bin/node", "/usr/local/bin/node", "node").firstOrNull { file(it).exists() } ?: "node"
                commandLine(nodeBin, "tools/sync-curated-playlists.js")
                isIgnoreExitValue = true
            }
        } catch (e: Exception) {
            logger.warn("Could not execute node syncCuratedPlaylists, using cached curated_playlists.json: ${e.message}")
        }
    }
}

tasks.named("preBuild") {
    dependsOn("syncCuratedPlaylists")
}
