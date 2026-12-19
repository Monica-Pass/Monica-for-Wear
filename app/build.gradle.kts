import com.android.build.api.variant.FilterConfiguration

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Preview builds published by .github/workflows/wear-preview.yml pass
// -PpreviewVersionSuffix=build.yyyyMMddHHmm so every preview APK carries a distinct versionName.
val previewVersionSuffix = providers.gradleProperty("previewVersionSuffix")
    .orNull?.trim()?.takeIf { it.isNotEmpty() }
val baseVersionName = "1.0.0"
val resolvedVersionName = if (previewVersionSuffix != null) "$baseVersionName-$previewVersionSuffix" else baseVersionName

// Release signing is opt-in so local builds keep producing unsigned APKs, matching scripts/verify.ps1.
// CI passes the four values as environment variables so secrets never reach a shell command line;
// gradle properties win when both are present. Anything missing leaves the release build unsigned.
fun signingValue(propertyName: String, envName: String): String? =
    providers.gradleProperty(propertyName).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.environmentVariable(envName).orNull?.trim()?.takeIf { it.isNotEmpty() }

val signingStoreFile = signingValue("monicaSigningStoreFile", "MONICA_SIGNING_STORE_FILE")
val signingStorePassword = signingValue("monicaSigningStorePassword", "MONICA_SIGNING_STORE_PASSWORD")
val signingKeyAlias = signingValue("monicaSigningKeyAlias", "MONICA_SIGNING_KEY_ALIAS")
val signingKeyPassword = signingValue("monicaSigningKeyPassword", "MONICA_SIGNING_KEY_PASSWORD")
val hasSigningMaterial = listOf(signingStoreFile, signingStorePassword, signingKeyAlias, signingKeyPassword)
    .all { it != null }

val wearAbis = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")

android { namespace = "ru.monica.wear"; compileSdk = 37
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    defaultConfig {
        applicationId = "ru.monica.wear"
        minSdk = 30
        targetSdk = 35
        // Intentionally frozen: same-signature sideloaded previews must stay mutually replaceable
        // for rollback, so preview builds only change versionName.
        versionCode = 1
        versionName = resolvedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    androidResources { localeFilters += listOf("en", "zh", "zh-rCN") }
    buildFeatures { compose = true }
    signingConfigs {
        if (hasSigningMaterial) {
            create("preview") {
                storeFile = file(signingStoreFile!!)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("preview")
        }
    }
    splits {
        abi {
            isEnable = true
            reset()
            include(*wearAbis.toTypedArray())
            isUniversalApk = true
        }
    }
    packaging {
        dex { useLegacyPackaging = true }
        jniLibs { useLegacyPackaging = true }
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/androidx/**",
            "DebugProbesKt.bin",
            "kotlin/**/*.kotlin_builtins",
        )
    }
}

// Keep APK names self-describing and uppercase, matching the Android release assets.
// Unsigned releases and non-release variants are marked so they cannot be mistaken for the
// signed preview build that shares the same versionName.
androidComponents {
    onVariants(selector().all()) { variant ->
        val variantSuffix = when {
            variant.buildType == "release" && !hasSigningMaterial -> "-unsigned"
            variant.buildType != "release" -> "-${variant.buildType}"
            else -> ""
        }
        variant.outputs.forEach { output ->
            val abi = output.filters
                .firstOrNull { it.filterType == FilterConfiguration.FilterType.ABI }
                ?.identifier
            val archTag = abi ?: "universal"
            output.outputFileName.set("Monica-Wear-$archTag-$resolvedVersionName$variantSuffix.APK")
        }
    }
}

// The JNI library is not committed, so every clean checkout rebuilds it with the host toolchain.
// Windows keeps the original PowerShell script; other hosts (including CI) use the bash equivalent.
val isWindowsHost = System.getProperty("os.name").lowercase().contains("win")
val nativeScript = if (isWindowsHost) "scripts/build-native.ps1" else "scripts/build-native.sh"
val skipNativeBuild = providers.gradleProperty("skipNativeBuild")
    .orNull?.trim()?.equals("true", ignoreCase = true) == true

val prepareNative by tasks.registering(Exec::class) {
    workingDir(rootDir)
    inputs.files(fileTree("../native/transport/src"), fileTree("../native/bridge/src"))
    inputs.files(
        "../native/transport/Cargo.toml",
        "../native/transport/Cargo.lock",
        "../native/bridge/Cargo.toml",
        "../native/bridge/Cargo.lock",
        rootProject.file(nativeScript),
    )
    outputs.files(wearAbis.map { "src/main/jniLibs/$it/libmonica_wear_sync.so" })
    if (isWindowsHost) {
        commandLine(
            "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass",
            "-File", rootProject.file(nativeScript).absolutePath,
        )
    } else {
        commandLine("bash", rootProject.file(nativeScript).absolutePath)
    }
}
if (!skipNativeBuild) {
    tasks.named("preBuild").configure { dependsOn(prepareNative) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-process:2.11.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.graphics:graphics-shapes:1.1.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.wear.compose:compose-navigation:1.7.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
