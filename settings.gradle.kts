// Google's mirror of Maven Central: Central itself rate-limits this build host.
pluginManagement { repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2/"); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2/") } }
rootProject.name = "lumen-launcher"
include(":app")
