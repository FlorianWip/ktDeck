# Build and release ktDeck

ktDeck ships native installers with a bundled Java runtime. Build each installer on its target operating system and CPU architecture using a JDK 25 for that platform. The release workflow uses Eclipse Temurin.

| Platform | Release asset | Build tools |
| --- | --- | --- |
| macOS 15, Apple Silicon | `ktDeck-<version>-macos-arm64.dmg` | Xcode Command Line Tools |
| macOS 15, Intel | `ktDeck-<version>-macos-x64.dmg` | Xcode Command Line Tools |
| Windows x64 | `ktDeck-<version>-windows-x64.msi` | WiX Toolset 3.14 |
| Ubuntu 24.04 and compatible Debian-based x64 systems | `ktDeck-<version>-linux-x64.deb` | `fakeroot` and `dpkg-deb` |

## Build locally

From the repository root, set `JAVA_HOME` to a JDK 25 and run the checked-in wrapper. Use `gradlew.bat` on Windows.

```sh
./gradlew jvmTest jsNodeTest
./gradlew packageApp
./gradlew releaseInformation packageDistributionForCurrentOS
```

The app image and installers are in `build/compose/binaries/main`. The app image can be run directly for development or used to test a modified library. The release information is in `build/release-information`. It includes the resolved runtime versions, license texts found in the artifacts and additional notices maintained in `packaging/legal`.

When adding or updating a runtime dependency, compare the selected artifact's license and notices with the inventory. Add missing license and attribution files to `packaging/legal`, review the licensing of bundled native executables and update the provenance and corresponding source links. The release build checks that every resolved module has a license classification.

## Prepare a GitHub release

1. Set `ktdeckVersion` in [gradle.properties](../gradle.properties) and add a matching top entry in [CHANGELOG.md](../CHANGELOG.md). Use `YY.major.smallRelease`. For example, `26.0.0` is the first release of 2026. Both release counters range from 0 to 99 for compatibility with the Apple bundle version. Leave the Windows installer upgrade UUID fixed so future MSI releases recognize existing installations.
2. Push the changes and run **Actions → Release → Run workflow** on the branch to test the release process. The workflow runs the JVM and shared tests, builds all four installers and uploads `release-assets` with the license inventories, source archives and SHA-256 checksums. To create a GitHub release draft, push the matching tag, for example `v26.0.0`. If a draft already exists, use the new workflow artifact to review rebuilt files before updating its assets.
3. Download the draft assets and test install, launch, **Settings → About ktDeck**, upgrade and uninstall on each target platform. Check that the release's Java sources match the runtime versions in `build.properties` and that the shipped native components' notices and corresponding source are covered. The workflow includes the Pty4J upstream tree beside its Maven source JAR. Review the Skia native third-party notices for each target build.
4. Sign and notarize the macOS app and DMG using the distribution owner's Developer ID and Apple notarization credentials. Sign the Windows MSI with a trusted code-signing certificate if distributing a signed Windows build. The current workflow generates draft assets without public distribution signatures. If you replace an installer in the draft, regenerate and replace `SHA256SUMS.txt` from the exact published files.
5. Before publishing, verify that the distribution owner has provided the applicable legal identity and contact information for the planned distribution. The repository documents how the app handles data in [English](privacy.md) and [German](datenschutz.md). Publish the draft from GitHub after reviewing it.

[Compose packaging](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html) · [JDK 25 packaging prerequisites](https://docs.oracle.com/en/java/javase/25/jpackage/packaging-overview.html) · [Apple bundle version](https://developer.apple.com/library/archive/documentation/General/Reference/InfoPlistKeyReference/Articles/CoreFoundationKeys.html#//apple_ref/doc/uid/TP40009251-SW6) · [Apple notarization](https://developer.apple.com/documentation/security/notarizing-macos-software-before-distribution) · [GitHub releases](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository)
