pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven {
            name = "VolcenginePicoSpatial"
            url = uri("https://artifact.bytedance.com/repository/Volcengine")
            content {
                includeGroupByRegex("com\\.pico.*")
                includeGroupByRegex("com\\.bytedance.*")
            }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            name = "VolcenginePicoSpatial"
            url = uri("https://artifact.bytedance.com/repository/Volcengine")
            content {
                includeGroupByRegex("com\\.pico.*")
                includeGroupByRegex("com\\.bytedance.*")
            }
        }
    }
}

rootProject.name = "AetherXRPico"
include(":app")
