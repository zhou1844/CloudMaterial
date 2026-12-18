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
    }
}

rootProject.name = "CloudMusicMD3"

// Stage 1: Pure Kotlin Core & Independent Protocol Engine
include(":core:model")
include(":core:logger")
include(":core:ncm-api")

// Stage 2: Persistence, Design System & App Shell
include(":app")
include(":core:database")
include(":core:datastore")
include(":core:designsystem")

// Stage 3: Audio Playback Engine, 10-Band EQ & Media Downloader
include(":core:audio")
include(":core:download")

// Stage 4: Five Core Business Feature Modules
include(":feature:recommend")
include(":feature:discover")
include(":feature:search")
include(":feature:roam")
include(":feature:profile")

// Stage 5: Immersive Full-Screen Player & In-App DevTools Console
include(":feature:player")
include(":feature:devtools")
