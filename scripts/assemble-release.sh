#!/usr/bin/env bash
set -euo pipefail

dist="$1"
version="$2"
prefix="ktDeck-$version"
java_versions=()

for target in macos-arm64.dmg macos-x64.dmg windows-x64.msi linux-x64.deb; do
    platform="${target%.*}"
    info="$dist/$prefix-$platform-release-information.tar.gz"
    test -s "$dist/$prefix-$target"
    tar -xOzf "$info" ./libraries.tsv | awk -F '\t' '
        $1 == "org.jetbrains.jediterm:jediterm-core" { jediterm = ($2 == "3.72") }
        $1 == "org.jetbrains.pty4j:pty4j" { pty4j = ($2 == "0.13.1") }
        END {
            if (!jediterm || !pty4j) {
                print "Review the pinned JediTerm and Pty4J sources for this runtime inventory." > "/dev/stderr"
                exit 1
            }
        }
    '
    properties="$(tar -xOzf "$info" ./build.properties)"
    if ! grep -Fxq "version=$version" <<< "$properties" || ! grep -Fxq 'javaVendor=Eclipse Adoptium' <<< "$properties"; then
        echo "Unexpected app version or Java vendor in $info." >&2
        exit 1
    fi
    java_version="$(sed -n 's/^javaRuntimeVersion=//p' <<< "$properties")"
    if [[ ! "$java_version" =~ ^25(\.[0-9]+){0,3}\+[0-9]+(-LTS)?$ ]]; then
        echo "Unexpected Java runtime version in $info: $java_version" >&2
        exit 1
    fi
    java_versions+=("${java_version%-LTS}")
done

curl --fail --location --silent --show-error --retry 3 \
    'https://packages.jetbrains.team/maven/p/ij/intellij-dependencies/org/jetbrains/jediterm/jediterm-core/3.72/jediterm-core-3.72-sources.jar' \
    -o "$dist/jediterm-core-3.72-sources.jar"
curl --fail --location --silent --show-error --retry 3 \
    'https://github.com/JetBrains/jediterm/archive/97c49c88c4a41c2213072281f5c936ecb8753fb5.tar.gz' \
    -o "$dist/jediterm-3.72-upstream-source.tar.gz"
curl --fail --location --silent --show-error --retry 3 \
    'https://repo.maven.apache.org/maven2/org/jetbrains/pty4j/pty4j/0.13.1/pty4j-0.13.1-sources.jar' \
    -o "$dist/pty4j-0.13.1-sources.jar"
curl --fail --location --silent --show-error --retry 3 \
    'https://github.com/JetBrains/pty4j/archive/f2c8f9911bbf096518444a8f3740f06c45b83e9c.tar.gz' \
    -o "$dist/pty4j-0.13.1-upstream-source.tar.gz"

while IFS= read -r runtime; do
    archive="OpenJDK25U-jdk-sources_${runtime//+/_}.tar.gz"
    curl --fail --location --silent --show-error --retry 3 \
        "https://github.com/adoptium/temurin25-binaries/releases/download/jdk-${runtime/+/%2B}/$archive" \
        -o "$dist/$archive"
done < <(printf '%s\n' "${java_versions[@]}" | sort -u)

(
    cd "$dist"
    sha256sum -- *.dmg *.msi *.deb *.tar.gz *.jar > SHA256SUMS.txt
)
