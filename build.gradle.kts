plugins {
    kotlin("jvm") version "2.4.10"
    application
}

group = "de.florianwip"
version = "1.0.0"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(25)
}

application {
    mainClass.set("de.florianwip.application.MainKt")
}

tasks.test {
    useJUnitPlatform()
}
