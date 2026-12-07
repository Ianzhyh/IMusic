pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Glasmio 本地源码发布（./gradlew publishToMavenLocal）优先于 Maven Central，
        // 这样能用到最新源码里的 GlasmioNavigationBarWithTrailingItem / 压缩粘连效果。
        mavenLocal()
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "IanMusic"
include(":app")

// ── Glasmio 本地源码复合构建（按需裁剪 SF Symbols，避免打包 71MB 全量图标库）──
val glasmioDirPath = providers.gradleProperty("glasmio.sourceDir")
    .orElse("E:/Windows/download/Glasmio-main")
    .get()
val glasmioDir = file(glasmioDirPath)
if (providers.gradleProperty("glasmio.source").orElse("true").get() == "true" &&
    glasmioDir.resolve("settings.gradle.kts").isFile
) {
    includeBuild(glasmioDir)
}