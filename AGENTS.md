# ktDeck development

ktDeck ships a Compose Multiplatform desktop app for macOS, Windows and Linux. The portable editor and layout rules in `commonMain` also run on Kotlin/JS. Keep desktop I/O, SSH, PTYs and host integration in `jvmMain`.

Use JDK 25 and the checked-in Gradle Wrapper. Run `./gradlew jvmTest jsNodeTest` for model tests and `./gradlew packageApp` for the desktop image. Follow [CONTRIBUTING.md](CONTRIBUTING.md) and the [Kotlin review workflow](docs/kotlin-review.md).
