import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val signingProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.isFile) {
    localPropertiesFile.inputStream().use { signingProperties.load(it) }
}

fun signingProperty(name: String): String? =
    signingProperties.getProperty(name)?.takeIf { it.isNotBlank() }
        ?: System.getenv(name)?.takeIf { it.isNotBlank() }

val keystoreFile = signingProperty("LUNA_KEYSTORE_PATH")?.let { rootProject.file(it) }
val mornyeVersion = providers.fileContents(rootProject.layout.projectDirectory.file("engine/mornye-version.txt"))
    .asText.get().trim()
require(Regex("""\d+\.\d+\.\d+""").matches(mornyeVersion)) { "Invalid bundled Mornye version" }

android {
    namespace = "com.luna.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.luna.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 29
        versionName = "1.4.8"
        buildConfigField("String", "MORNYE_VERSION", "\"\"")

        resourceConfigurations += listOf("en", "in", "id")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("sideload") {
            dimension = "distribution"
            applicationIdSuffix = ".sideload"
            buildConfigField("Boolean", "IS_SIDELOAD", "true")
            buildConfigField("String", "MORNYE_VERSION", "\"$mornyeVersion\"")
            resValue("string", "app_name", "Luna")
            // yt-dlp ships Python + ffmpeg per ABI; keep real phones (arm64) and the x86_64 emulator only.
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("Boolean", "IS_SIDELOAD", "false")
            resValue("string", "app_name", "Luna")
        }
    }

    if (keystoreFile?.isFile == true) {
        signingConfigs {
            create("release") {
                storeFile = keystoreFile
                storePassword = signingProperty("LUNA_KEYSTORE_PASSWORD")
                keyAlias = signingProperty("LUNA_KEY_ALIAS")
                keyPassword = signingProperty("LUNA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (signingConfigs.findByName("release") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/*.version"
            excludes += "/META-INF/*.kotlin_module"
            excludes += "/DebugProbesKt.bin"
            excludes += "/kotlin-tooling-metadata.json"
            excludes += "/kotlin/**.kotlin_builtins"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        // youtubedl-android needs its native libraries extracted to disk.
        jniLibs { useLegacyPackaging = true }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    ksp(libs.androidx.room.compiler)
    // Advanced engine: sideload flavor only (the play build stays free of yt-dlp).
    "sideloadImplementation"(libs.youtubedl.library)
    "sideloadImplementation"(libs.youtubedl.ffmpeg)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation("org.json:json:20240303")
    debugImplementation(libs.androidx.ui.tooling)
}

// The sideload release targets modern phones only: drop the x86_64 emulator libraries (about half of the
// yt-dlp payload). The Play build keeps every ABI so it still runs on 32-bit and x86 devices.
androidComponents.onVariants(
    androidComponents.selector().withBuildType("release").withFlavor("distribution" to "sideload"),
) { variant ->
    variant.packaging.jniLibs.excludes.addAll("**/x86_64/**", "**/x86/**", "**/armeabi-v7a/**")
}

// Every assemble<Variant> also drops a named APK in <root>/dist/<variant>/ for easy access.
androidComponents.onVariants { variant ->
    val cap = variant.name.replaceFirstChar { it.uppercase() }
    val apkDir = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.APK)
    val versionName = android.defaultConfig.versionName
    val copyTask = tasks.register<Copy>("copy${cap}ApkToDist") {
        from(apkDir) { include("*.apk") }
        into(rootProject.layout.projectDirectory.dir("dist/${variant.name}"))
        rename { "luna-${variant.name}-$versionName.apk" }
    }
    tasks.matching { it.name == "assemble$cap" }.configureEach { finalizedBy(copyTask) }
}
