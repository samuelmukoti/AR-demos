pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "AR-demos"
include(":core-logic")
include(":core-xr")
include(":wobblestack-engine")
include(":kitewake-engine")
include(":relay-server")
include(":roomcraft-logic")
include(":spotlight-logic")
include(":orbitdash-logic")
include(":app-wobblestack")
include(":app-kitewake")
include(":app-designstudio")
include(":app-showcase")
include(":app-spatialdash")
include(":app-launcher")