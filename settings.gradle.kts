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
        google()
        mavenCentral()
    }
}
rootProject.name = "SiyahSancak"
include(
    ":app",
    ":mobile",
    ":app-common",
    ":ui",
    ":core:model",
    ":core:database",
    ":core:settings",
    ":core:network",
    ":core:source",
    ":core:source-m3u",
    ":core:source-xstream",
    ":core:source-stalker",
    ":core:sync",
    ":core:epg",
    ":core:player",
    ":core:recording",
    ":core:update",
    ":feature:playlists",
    ":feature:live",
    ":feature:player",
    ":feature:epg",
    ":feature:library",
    ":feature:settings",
    ":feature:multiwall",
    ":feature:recordings",
)
