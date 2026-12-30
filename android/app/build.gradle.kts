plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.vogsphere.tetnic.wallet"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.vogsphere.tetnic.wallet"
        minSdk = 26
        targetSdk = 35
        // Instrumented tests (review point 1, Claude 2026-12-16): the login key's user-auth rules can only
        // be proven on a real device, where AndroidKeyStore enforces them. Run with
        // ./gradlew :app:connectedProdDebugAndroidTest.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Raised per build (Claude, 2026-12-16): each new APK must carry a higher code or Android treats it as
        // the same install. Debug key stays until the release key is picked (INSTALL_FAILED_UPDATE_INCOMPATIBLE
        // across keys). versionCode 9 is version 9 (Claude, 2026-12-16): the chat header as one quiet row
        // (agent pill, conversations behind an icon), the 20-second "still waiting" line with Stop, and the
        // About page with the fonts' open-source licences. 8 is the M-33 look merge: the prototype's style on
        // all five screens, the chat's new input line and per-failure error messages (H). 7 is the app after the
        // faults-1216 merge: a saved tetnic's token stores on Android 12+ (the Keystore makes the IV), a claim
        // whose token could not be kept is named as its own result, and the login key survives an unreadable
        // auth-type read. 6 is devkeys-1216, which stays out.
        versionCode = 36
        versionName = "0.1.0"
        // -PabiOnly=arm64-v8a builds a phone-only APK (smaller to send); default = arm64-v8a, armeabi-v7a, x86_64
        (project.findProperty("abiOnly") as String?)?.let { ndk { abiFilters += it } }
    }

    flavorDimensions += "test"
    productFlavors {
        // The normal app: real applicationId, no test channel. Default so plain builds and every
        // release are prod (a single e2e flavor made release builds come out as the .e2e test app).
        create("prod") {
            dimension = "test"
            isDefault = true
        }
        create("e2e") {
            dimension = "test"
            applicationIdSuffix = ".e2e"
            // TEST-ONLY: remote-control channel, debug-only, never in release builds
            isDefault = false
        }
    }

    buildTypes {
        debug {
            // tailnet dev hosts may still be plain HTTP; release builds are HTTPS only (ARCHITECTURE: Communications)
            manifestPlaceholders["cleartext"] = "true"
        }
        release {
            isMinifyEnabled = false
            manifestPlaceholders["cleartext"] = "false"
            // Unsigned: sign it with your own key.
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/module-info.class",
                                            "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
                // libmcljava.so stays stored (uncompressed, page-aligned) inside the signed APK and is loaded from
                // there, never extracted to disk, so the APK signature covers the code that runs (native/mcl/README.md)
                jniLibs.useLegacyPackaging = false }
    testOptions { unitTests.all { it.systemProperty("java.library.path", file("src/main/cpp/walletkeys/build/host").path + ":" + (System.getenv("TETNIC_LIB") ?: "")) } }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    // Login-key unlock (M-2 fix, 2026-12-16): BiometricPrompt hosts the fingerprint/device-credential
    // prompt; fragment is its required host activity base.
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // client SDK (ARCHITECTURE: wallet layer plan): tetnic-apis + vog-mcl wrapper; libmcljava.so per ABI in jniLibs
    implementation(files("libs/tetnic-apis-0.1.0.jar", "libs/vog-mcl-0.1.0.jar"))
    implementation("com.google.guava:guava:33.4.8-android")          // undeclared dependency of tetnic-apis
    implementation("org.apache.logging.log4j:log4j-api:2.25.1")
    implementation("org.apache.logging.log4j:log4j-core:2.25.1")

    // QR capture + decode (CameraX for capture, ZXing core for decode — NOT ML Kit)
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")   // android.jar's org.json is a stub in plain unit tests
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")  // M-33 fault 2: cancellation is not an error

    // Instrumented tests run on the emulator/device against the real AndroidKeyStore (review point 1).
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
}
