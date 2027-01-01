pluginManagement {
    repositories {
        // 阿里云镜像优先，国内拉 mavenCentral 慢/超时会卡死构建
        maven("https://maven.aliyun.com/repository/central")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven.aliyun.com/repository/central")
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        // SuperLyric / SuperLyricX 歌词 SDK 发布在 JitPack（仅放行 HChenX 作者 group，避免其他依赖额外查询）
        maven("https://jitpack.io") {
            mavenContent {
                includeGroupByRegex("com\\.github\\.HChenX.*")
            }
        }
    }
}

rootProject.name = "REmusic"
include(":app")
include(":hidden-api")
