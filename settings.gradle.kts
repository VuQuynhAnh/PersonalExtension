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

rootProject.name = "personalextension"

// App chủ, phần dùng chung, và mỗi tiện ích một module (thêm tiện ích: thêm module ở đây, rồi một dòng PluginRegistry)
include(":app")
include(":core:api", ":core:ui")
include(":plugins:gmail", ":plugins:lunarcalendar", ":plugins:circlesearch", ":plugins:navrelay", ":plugins:swapplan")
