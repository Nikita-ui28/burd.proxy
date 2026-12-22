pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("amneziawg-android/gradle/libs.versions.toml"))
        }
    }
}
rootProject.name = "warp-proxy"
include(":app")
include(":tunnel")
project(":tunnel").projectDir = file("amneziawg-android/tunnel")
