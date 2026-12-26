# Contributing to ktDeck

Use JDK 25 and the Gradle Wrapper from the repository root. Start the app with `./gradlew run` and run `./gradlew build` before submitting changes. On Windows, use `./gradlew.bat`. The app builds from this repository and its declared dependencies.

Changes to workspace and editor behavior should preserve compatibility with saved sessions and existing document formats. Add a focused regression test when changing shared logic. For changes to native integration or the UI, record the operating system and the [manual checks](docs/development.md#desktop-checklist) you ran. Use an isolated [data directory](docs/data-and-migration.md#development-and-test-data) for smoke tests.

When opening a pull request, describe the user-facing change, the checks you ran, and any platform-specific behavior you observed. For UI changes, include a screenshot if it helps demonstrate the difference.

For bug reports, include the ktDeck version, OS and architecture, steps to reproduce, and the expected and observed behavior. Redact hostnames, usernames, private key paths, authentication data and any confidential file contents from logs and screenshots.

By contributing, you agree to license your contribution under the [project license](LICENSE).

Use the [Kotlin review workflow](docs/kotlin-review.md) for new and revised Kotlin code.
