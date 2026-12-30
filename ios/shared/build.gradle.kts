// The iPhone app is the Android app: the same Kotlin files, compiled for iOS. What only Android has is left out here (see `androidOnly`)
// and written again in src/iosMain, under the same package and name. The Android build knows nothing of this folder.
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
}

val androidOnly = file("android-only.txt").readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }

val sharedSources by tasks.registering(Sync::class) {
    from("../../android/app/src/main/java") { include("**/*.kt"); androidOnly.forEach { exclude(it) } }
    // Kotlin for Android sees java.lang and Dispatchers.IO without an import
    filter { if (it.startsWith("package ")) "$it; import java.lang.*; import kotlinx.coroutines.IO; import kotlin.concurrent.Volatile; import kotlin.jvm.JvmInline" else it }
    into(layout.buildDirectory.dir("android-sources"))
}

// The wallet key library, built by ios/native/walletkeys/build-ios.sh. It is taken from its build folder (or from WALLETKEYS_LIB_DIR):
// each target takes its own slice from there, and src/iosWalletKeys is compiled instead of src/iosNoWalletKeys (which
// says that the library is not built). One switch, nothing else to edit.
val walletKeysLib: String? = (System.getenv("WALLETKEYS_LIB_DIR")?.takeIf { it.isNotBlank() } ?: file("../native/walletkeys/build").path)
    .takeIf { file("$it/ios-arm64/libtetnicwalletkeys.a").exists() && file("$it/ios-simulator-arm64/libtetnicwalletkeys.a").exists() }

kotlin {
    compilerOptions { freeCompilerArgs.addAll("-Xallow-kotlin-package", "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi", "-opt-in=kotlinx.cinterop.ExperimentalForeignApi") }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework { baseName = "TetnicShared"; isStatic = true }
        if (walletKeysLib != null) {
            target.compilations.getByName("main").cinterops.create("walletkeys") {
                defFile(project.file("../native/walletkeys/walletkeys.def"))
                includeDirs(project.file("../native/walletkeys"))
                // the def names the archive; this says where the one for this target is
                extraOpts("-libraryPath", "$walletKeysLib/" + if (target.name == "iosArm64") "ios-arm64" else "ios-simulator-arm64")
            }
        }
    }
    sourceSets {
        iosMain {
            kotlin.srcDir(sharedSources)
            kotlin.srcDir(if (walletKeysLib != null) "src/iosWalletKeys/kotlin" else "src/iosNoWalletKeys/kotlin")
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation("org.jetbrains.compose.ui:ui-backhandler:1.12.2")
                implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            }
        }
    }
}
