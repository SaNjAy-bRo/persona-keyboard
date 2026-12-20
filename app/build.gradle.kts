plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.persona.keyboard"
    compileSdk = 35
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "com.persona.keyboard"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "1.5.1"
        // The architectures the Rust engine is built for (phones, and emulators on x86_64).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        buildConfigField("String", "UPDATE_URL", "\"https://github.com/SaNjAy-bRo/persona-keyboard/releases/latest/download/update.json\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key so `assembleRelease` produces an installable APK out of the box.
            signingConfig = signingConfigs.getByName("debug")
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
    androidResources {
        noCompress += listOf("tsv")
    }
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("rustJniLibs"))
    packaging {
        jniLibs.useLegacyPackaging = false
    }
}

// ---------- Rust typing engine (native/) ----------

val nativeDir = rootProject.file("native")
val cargo: String = listOf(System.getenv("CARGO"), "${System.getProperty("user.home")}/.cargo/bin/cargo")
    .firstOrNull { it != null && File(it).canExecute() } ?: "cargo"
val rustSources = fileTree(nativeDir) { include("src/**", "data/**", "Cargo.toml", "Cargo.lock") }

/** Builds the engine for phones (arm64, armv7) and emulators (x86_64) into build/rustJniLibs. */
val cargoAndroid by tasks.registering(Exec::class) {
    val out = layout.buildDirectory.dir("rustJniLibs")
    inputs.files(rustSources)
    outputs.dir(out)
    workingDir = nativeDir
    doFirst {
        environment("ANDROID_NDK_HOME", android.ndkDirectory.absolutePath)
        environment("PATH", "${File(cargo).parent ?: ""}:${System.getenv("PATH")}")
    }
    commandLine(
        cargo, "ndk", "-t", "arm64-v8a", "-t", "armeabi-v7a", "-t", "x86_64", "-P", "26",
        "-o", out.get().asFile.absolutePath, "build", "--release",
    )
}

/** Builds the engine for this computer, so unit tests run against the real Rust code. */
val cargoHost by tasks.registering(Exec::class) {
    inputs.files(rustSources)
    outputs.dir(nativeDir.resolve("target/release"))
    workingDir = nativeDir
    environment("PATH", "${File(cargo).parent ?: ""}:${System.getenv("PATH")}")
    commandLine(cargo, "build", "--release")
}

tasks.named("preBuild") { dependsOn(cargoAndroid) }
tasks.withType<Test>().configureEach {
    dependsOn(cargoHost)
    systemProperty("java.library.path", nativeDir.resolve("target/release").absolutePath)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    implementation("androidx.emoji2:emoji2:1.5.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")

    testImplementation("junit:junit:4.13.2")
}
