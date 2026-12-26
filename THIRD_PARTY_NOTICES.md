# Third-party notices

ktDeck is distributed under the Apache License 2.0. The components below retain their own licenses. For the versions in a specific installer, use the `libraries.tsv` file from its release information archive or open **Settings → About ktDeck → Libraries and licenses**. The build inventories the complete Maven runtime classpath and copies the license and notice documents found in those JARs. The runtime keeps the original JARs separate and preserves their embedded notices.

## Bundled components

### Compose Multiplatform, AndroidX, Kotlin, KotlinX, JetBrains annotations and the JBR API

Apache-2.0. The per-build inventory links to the originating projects.

### Apache MINA SSHD

Apache-2.0 with Apache license and NOTICE files in each delivered JAR. [Apache MINA](https://mina.apache.org/sshd-project/)

### Bouncy Castle

Bouncy Castle license. The JARs supply their full license and attribution. [Bouncy Castle](https://www.bouncycastle.org/resources/java/)

### JNA

Apache-2.0 or LGPL-2.1-or-later, with both texts in the JARs. This distribution uses the Apache-2.0 option. [JNA](https://github.com/java-native-access/jna)

### SLF4J

MIT for SLF4J API and Simple. The JCL-over-SLF4J adapter is Apache-2.0. [SLF4J](https://www.slf4j.org/)

### JediTerm Core 3.72

LGPL-3.0 for the exact artifact declared by JetBrains. [LGPL text](packaging/legal/LGPL-3.0.txt) and [GPL text](packaging/legal/GPL-3.0.txt). [Published source JAR](https://packages.jetbrains.team/maven/p/ij/intellij-dependencies/org/jetbrains/jediterm/jediterm-core/3.72/jediterm-core-3.72-sources.jar) · [Pinned upstream build and source](https://github.com/JetBrains/jediterm/tree/97c49c88c4a41c2213072281f5c936ecb8753fb5)

### Pty4J 0.13.1

[EPL-1.0](src/jvmMain/resources/de/florianwip/ktdeck/licenses/Pty4J-EPL-1.0.txt). See the [Pty4J notice](packaging/legal/Pty4J-NOTICE.txt) for ELT and JPty, and the [WinPty](packaging/legal/WinPty-MIT.txt) and [Microsoft Windows Terminal](packaging/legal/Windows-Terminal-MIT.txt) licenses for the bundled Windows binaries. [Published source JAR](https://repo.maven.apache.org/maven2/org/jetbrains/pty4j/pty4j/0.13.1/pty4j-0.13.1-sources.jar) · [Pinned upstream source including native code](https://github.com/JetBrains/pty4j/tree/f2c8f9911bbf096518444a8f3740f06c45b83e9c)

### Skiko and Skia

Apache-2.0 for Skiko, with a [Skiko notice](packaging/legal/Skiko-NOTICE.txt), and the [Skia BSD license](packaging/legal/Skia-BSD-3-Clause.txt). Skiko 0.9.37.4 uses Skia revision `80d088a`. [Pinned Skiko build properties](https://github.com/JetBrains/skiko/blob/v0.9.37.4/skiko/gradle.properties)

Additional notices cover [Expat](packaging/legal/skia/Expat-MIT.txt), [HarfBuzz](packaging/legal/skia/HarfBuzz-COPYING.txt), [ICU 74](packaging/legal/skia/ICU74-LICENSE.txt), [libjpeg-turbo](packaging/legal/skia/LibJPEG-Turbo-LICENSE.txt) and the [Independent JPEG Group](packaging/legal/skia/LibJPEG-Turbo-README.ijg.txt), [libpng](packaging/legal/skia/LibPNG-LICENSE.txt), [libwebp](packaging/legal/skia/LibWebP-COPYING.txt) with its [patent grant](packaging/legal/skia/LibWebP-PATENTS.txt), and [Wuffs](packaging/legal/skia/Wuffs-LICENSE.txt). [Skia dependency revisions](https://github.com/google/skia/blob/80d088a/DEPS)

### Material Icons Outlined

Apache-2.0. [Bundled license](src/jvmMain/resources/de/florianwip/ktdeck/icons/LICENSE) · [Google Material Icons](https://github.com/google/material-design-icons)

### Eclipse Temurin

GPL-2.0 with the Classpath Exception and other component-specific terms. The installer includes the runtime's `legal` directory. The release includes the matching [Adoptium](https://github.com/adoptium/temurin25-binaries/releases) source archive for the runtime identified in `build.properties`.

## JediTerm replacement

JediTerm is used as a separate library. You may modify that library and reverse engineer ktDeck to debug modifications to JediTerm as permitted by the LGPL. Extract the upstream tree linked above, modify the source and build the core JAR with `./gradlew :core:jar` from that tree. To run ktDeck with a compatible modified JAR, replace the `jediterm-core-3.72.jar` alongside the other application JARs in a locally built app image. On macOS find the JAR in `ktDeck.app/Contents/app`. On Windows find it in the image's `app` directory. On Linux find it in `lib/app`. Replacing a file in a signed bundle invalidates that bundle's signature, so use a locally built image for this procedure. [Build instructions](docs/release.md)
