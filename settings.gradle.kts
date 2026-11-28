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

rootProject.name = "Artium"

include(":app")
include(":core:model")
include(":core:data")
include(":core:drawing")
include(":core:content")
include(":feature:learning")
include(":feature:practice")
include(":feature:library")
include(":feature:studio")
include(":feature:review")
include(":feature:settings")
