pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://repo.sendbird.com/public/maven") }
    }
}

rootProject.name = "Sendbird-Chat-LocalCaching-Sample-Android"

// Jetpack Compose sample (main)
include(":compose")
// View-based sample (Kotlin, XML layouts)
include(":views")
