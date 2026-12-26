import org.gradle.jvm.toolchain.JavaToolchainService
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    kotlin("multiplatform") version "2.3.21"
    kotlin("plugin.compose") version "2.3.21"
    id("org.jetbrains.compose") version "1.10.3"
}

group = "de.florianwip"

val appVersion = providers.gradleProperty("ktdeckVersion").get()
require(appVersion.matches(Regex("""(?:0[1-9]|[1-9][0-9])\.(?:0|[1-9][0-9]?)\.(?:0|[1-9][0-9]?)"""))) {
    "Set ktdeckVersion to YY.major.smallRelease in gradle.properties, for example 26.0.0."
}
version = appVersion
val desktopJavaVersion = 25

composeCompiler {
    targetKotlinPlatforms.set(setOf(KotlinPlatformType.jvm))
}

kotlin {
    jvmToolchain(desktopJavaVersion)
    jvm()
    js {
        nodejs()
    }

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation("org.jetbrains.compose.material3:material3:1.9.0-beta03")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
            implementation("org.apache.sshd:sshd-sftp:2.21.0")
            implementation("org.jetbrains.jediterm:jediterm-core:3.72")
            implementation("org.jetbrains.pty4j:pty4j:0.13.1")
            runtimeOnly("org.bouncycastle:bcpkix-jdk18on:1.87")
            runtimeOnly("org.slf4j:slf4j-simple:2.0.17")
        }
    }
}

val desktopLauncher = extensions.getByType<JavaToolchainService>().launcherFor {
    languageVersion.set(JavaLanguageVersion.of(desktopJavaVersion))
}

compose.desktop {
    application {
        mainClass = "de.florianwip.ktdeck.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        javaHome = desktopLauncher.get().metadata.installationPath.asFile.absolutePath
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "ktDeck"
            packageVersion = appVersion
            description = "Desktop workspace for SFTP, SSH, terminals and text files"
            vendor = "FlorianWip"
            licenseFile.set(project.file("LICENSE"))
            // Providers, locale data and ZIP support can be loaded at run time.
            modules(
                "java.desktop", "java.instrument", "java.management", "java.naming", "java.rmi",
                "java.security.jgss", "java.sql", "jdk.charsets", "jdk.crypto.ec", "jdk.localedata",
                "jdk.unsupported", "jdk.zipfs"
            )
            macOS {
                bundleID = "de.florianwip.ktdeck"
                packageBuildVersion = appVersion
                iconFile.set(project.file("packaging/ktDeck.icns"))
            }
            windows {
                iconFile.set(project.file("packaging/ktDeck.ico"))
                menu = true
                upgradeUuid = "099ae57e-9bcb-4a46-9e12-b24d454fcb06"
            }
            linux {
                iconFile.set(project.file("src/jvmMain/resources/de/florianwip/ktdeck/icons/app.png"))
                packageName = "ktdeck"
                appCategory = "Utility"
            }
        }
    }
}

tasks.register("packageApp") {
    group = "distribution"
    description = "Creates the ktDeck app image for the current desktop operating system."
    dependsOn("createDistributable")
}

tasks.register<Sync>("prepareDevApp") {
    group = "application"
    description = "Stages the desktop application and runtime dependencies for the local preview."
    from(tasks.named("jvmJar"))
    from(configurations.named("jvmRuntimeClasspath"))
    into(layout.buildDirectory.dir("dev/classpath"))
}

apply(from = "gradle/release-metadata.gradle.kts")
