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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // GitHub Packages requires authentication even for these public libraries.
        // Keep credentials in ~/.gradle/gradle.properties or environment variables.
        val localCredentials = java.util.Properties().apply {
            val propertiesFile = file("local.properties")
            if (propertiesFile.exists()) propertiesFile.inputStream().use { load(it) }
        }
        fun credential(property: String, vararg environmentNames: String): String? =
            providers.gradleProperty(property).orNull
                ?: localCredentials.getProperty(property)
                ?: environmentNames.firstNotNullOfOrNull { providers.environmentVariable(it).orNull }

        val githubUser = credential("gpr.user", "GITHUB_ACTOR", "GITHUB_USERNAME", "GH_USERNAME")
        val githubToken = credential("gpr.key", "GITHUB_TOKEN", "GH_TOKEN", "GITHUB_ACCESS_TOKEN")
        for (repository in listOf("sesl-androidx", "sesl-material-components-android", "oneui-design")) {
            maven {
                name = "tribalfs-${repository}"
                url = uri("https://maven.pkg.github.com/tribalfs/$repository")
                credentials {
                    username = githubUser ?: ""
                    password = githubToken ?: ""
                }
                content {
                    when (repository) {
                        "oneui-design" -> includeGroup("io.github.tribalfs")
                        "sesl-material-components-android" -> includeGroup("sesl.com.google.android.material")
                        else -> includeGroupByRegex("sesl\\.androidx\\..*")
                    }
                }
            }
        }
    }
}

rootProject.name = "Maet Player"
include(":app")
