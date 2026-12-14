plugins {
    id("com.google.gms.google-services")
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Values come from GitHub Secrets / environment variables at build time.
val supabaseUrl: String = System.getenv("SUPABASE_URL").orEmpty()
val supabaseAnonKey: String = System.getenv("SUPABASE_ANON_KEY").orEmpty()

// A release build without backend configuration would be useless, so fail early.
// Debug builds still work without it; the app then shows a "not configured" screen.
gradle.taskGraph.whenReady {
    val buildsRelease = allTasks.any { it.name.contains("Release", ignoreCase = true) }
    if (buildsRelease && (supabaseUrl.isBlank() || supabaseAnonKey.isBlank())) {
        throw GradleException(
            "SUPABASE_URL and SUPABASE_ANON_KEY must be set as environment variables for release builds."
        )
    }
}

// Room writes its schema here on every build; commit the files so migrations can be tested later.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

android {
    namespace = "com.chatx.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.chatx.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 55
        versionName = "0.48.0"

        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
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

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:33.5.1"))
    implementation("com.google.firebase:firebase-messaging-ktx")
    // java.time on Android 7 (minSdk 24)
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.2")
    implementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Hilt dependency injection
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Supabase (Auth + Postgrest + Realtime). Ktor Android engine is required by supabase-kt.
    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.realtime)
    implementation(libs.supabase.storage)
    // End-to-end encryption (Signal protocol)
    implementation(libs.libsignal.android)
    // Image loading for chat attachments
    implementation(libs.coil.compose)
    implementation(libs.ktor.client.android)

    // Encrypted storage for the auth session and the database key
    implementation(libs.androidx.security.crypto)

    // Local message history: Room on top of SQLCipher (encrypted SQLite)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation("net.zetetic:sqlcipher-android:${libs.versions.sqlcipher.get()}@aar")

    testImplementation(libs.junit)
    // Real libsignal for the JVM, so the encryption tests can run without a phone.
    // If its native library cannot load, those tests are skipped rather than failing the build.
    // Written out in full (like sqlcipher above) so the build does not depend on a catalog entry.
    testImplementation("org.signal:libsignal-client:${libs.versions.libsignal.get()}")
}
