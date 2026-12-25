# Kotlin Application Template

Minimal Kotlin/JDK 25 standalone application with Gradle Kotlin DSL and shared AI guidelines.

## Setup

1. Use **Use this template** on [GitHub](https://github.com/FlorianWip/kotlin-application-template), then clone with `--recurse-submodules` or initialize with `git submodule update --init --recursive`.
2. Replace `de.florianwip.application.MainKt` and `rootProject.name` to match the application.
3. With JDK 25 installed, run `./gradlew run` to execute or `./gradlew build` to compile.
4. For a distribution, use `./gradlew installDist`; this template does not imply a single fat JAR. Add packaging only if needed and approved.

No unnecessary framework or dependencies are included. Read `AGENTS.md`.
