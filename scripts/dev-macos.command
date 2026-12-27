#!/bin/bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

jdk25="${JAVA_HOME:-}"
if [[ ! -f "$jdk25/release" ]] || ! grep -q '^JAVA_VERSION="25[."]' "$jdk25/release"; then
    jdk25="$(/usr/libexec/java_home -F -v25 2>/dev/null || true)"
fi
if [[ -z "$jdk25" ]]; then
    for candidate in "$HOME"/.gradle/jdks/*/*/Contents/Home; do
        if [[ -f "$candidate/release" ]] && grep -q '^JAVA_VERSION="25[."]' "$candidate/release"; then
            jdk25="$candidate"
            break
        fi
    done
fi
if [[ -z "$jdk25" || ! -x "$jdk25/bin/java" ]]; then
    printf '%s\n' 'Für ktDeck Dev wird ein JDK 25 benötigt.' >&2
    exit 1
fi
export JAVA_HOME="$jdk25"

dev_dir="$root/build/dev"
mkdir -p "$dev_dir/data"
run_dir="$(mktemp -d "$dev_dir/watch.XXXXXXXX")"
app_pid=""
active_classpath=""

stop_preview() {
    if [[ -n "$app_pid" ]]; then
        kill "$app_pid" 2>/dev/null || true
        wait "$app_pid" 2>/dev/null || true
        app_pid=""
    fi
}

cleanup() {
    stop_preview
    rm -rf "$run_dir"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

source_signature() {
    {
        find src/commonMain src/jvmMain packaging -type f -print0 | xargs -0 shasum
        shasum build.gradle.kts settings.gradle.kts gradle.properties gradle/release-metadata.gradle.kts LICENSE NOTICE THIRD_PARTY_NOTICES.md CHANGELOG.md \
            docs/privacy.md docs/datenschutz.md
    } | LC_ALL=C sort | shasum
}

restart_preview() {
    if ! ./gradlew --console=plain prepareDevApp; then
        printf '%s\n' 'Der Build ist fehlgeschlagen. Die letzte Vorschau bleibt offen.'
        return
    fi

    local classpath
    classpath="$(mktemp -d "$run_dir/app.XXXXXXXX")"
    if ! cp -R "$dev_dir/classpath/." "$classpath/"; then
        printf '%s\n' 'Die neue Vorschau konnte nicht vorbereitet werden.' >&2
        return
    fi
    stop_preview
    if [[ -n "$active_classpath" ]]; then
        rm -rf "$active_classpath"
    fi
    active_classpath="$classpath"

    "$JAVA_HOME/bin/java" \
        -Dktdeck.dev=true "-Dktdeck.dataDir=$dev_dir/data" \
        '-Xdock:name=ktDeck Dev' "-Xdock:icon=$root/packaging/ktDeck.icns" \
        --enable-native-access=ALL-UNNAMED -cp "$active_classpath/*" de.florianwip.ktdeck.MainKt &
    app_pid=$!
}

printf '%s\n' 'ktDeck Dev beobachtet den Quellcode. Strg+C beendet die Vorschau.'
seen="$(source_signature)"
restart_preview
while true; do
    sleep 1
    if ! current="$(source_signature)"; then
        continue
    fi
    if [[ "$current" != "$seen" ]]; then
        seen="$current"
        restart_preview
    fi
done
