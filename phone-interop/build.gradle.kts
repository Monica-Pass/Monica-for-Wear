plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "ru.monica.wear.phoneinterop"
    compileSdk = 35
    defaultConfig { applicationId = "ru.monica.wear.phoneinterop"; minSdk = 30; targetSdk = 34 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    signingConfigs.getByName("debug") {
        // Must match the installed reference's standard debug certificate.
        storeFile = file(providers.gradleProperty("phoneDebugKeystore").orElse("${System.getenv("USERPROFILE")}/.android/debug.keystore").get())
    }
}
// A standalone harness must not shadow target-app Lifecycle classes with runner transitive versions.
configurations.matching { it.name.endsWith("RuntimeClasspath") }.configureEach {
    exclude(group = "androidx.lifecycle")
    exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-android")
    exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-core-jvm")
    exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-core")
}
dependencies {
    // Generated locally from reference build outputs, never package reference classes.
    compileOnly(files(rootProject.file(".local/phone-reference-classes.jar")))
    implementation("androidx.test:runner:1.6.2")
    implementation("androidx.test.ext:junit:1.2.1")
    implementation("junit:junit:4.13.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    compileOnly("androidx.room:room-ktx:2.6.1")
    compileOnly("androidx.lifecycle:lifecycle-viewmodel:2.8.7")
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.0")
}
