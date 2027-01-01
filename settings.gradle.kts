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

rootProject.name = "PixelPulse"

// Pragmatic Phase 1 modules — every module ships real code and tests.
// Deferred feature areas are registered in :core's FeatureRegistry and documented
// in docs/ARCHITECTURE.md rather than created as empty placeholder modules.
include(":app")
include(":core")
include(":intelligence")
include(":island")
include(":automation")
include(":settings")
