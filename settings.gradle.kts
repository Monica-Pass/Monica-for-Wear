pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "MonicaWearOS"
include(":app")
// Optional instrumentation against an already installed, debuggable Android reference.
if (providers.gradleProperty("phoneInterop").orNull == "true") include(":phone-interop")
