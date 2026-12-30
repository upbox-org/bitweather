pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Maven Central rate-limits Robolectric's large Android SDK jars per
        // address. Local builds use their own copies from ~/.m2 for exactly
        // that module; nothing else may come from ~/.m2.
        mavenLocal {
            content {
                includeModule("org.robolectric", "android-all-instrumented")
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "bitweather"
include(":app")
