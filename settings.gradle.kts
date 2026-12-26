pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google {
            content { includeGroupByRegex("androidx[.].*") }
        }
        exclusiveContent {
            forRepository {
                maven("https://packages.jetbrains.team/maven/p/ij/intellij-dependencies/")
            }
            filter { includeGroup("org.jetbrains.jediterm") }
        }
    }
}

rootProject.name = "ktDeck"
