pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
    // Kotlin 2.4 needs D8/R8 9.1.29 or later, but Android plugin 8.13.2 bundles 8.13.19.
    // Loading it here puts it ahead of the bundled copy. Remove this once the Android
    // plugin itself bundles a sufficient version.
    buildscript {
        repositories { google(); mavenCentral() }
        dependencies { classpath("com.android.tools:r8:9.1.57") }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Keyboard"
include(":app")
include(":qa-fixture")
