#!/usr/bin/env sh
# Small bootstrap wrapper for NEXUS Launcher. Downloads the pinned Gradle distribution once.
set -eu
GRADLE_VERSION="9.6.0"
GRADLE_HOME_BASE="${GRADLE_USER_HOME:-$HOME/.gradle}/nexus-bootstrap"
GRADLE_DIR="$GRADLE_HOME_BASE/gradle-$GRADLE_VERSION"
GRADLE_BIN="$GRADLE_DIR/bin/gradle"
ARCHIVE="$GRADLE_HOME_BASE/gradle-$GRADLE_VERSION-bin.zip"

if [ ! -x "$GRADLE_BIN" ]; then
  mkdir -p "$GRADLE_HOME_BASE"
  if [ ! -f "$ARCHIVE" ]; then
    if command -v curl >/dev/null 2>&1; then
      curl -fL "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip" -o "$ARCHIVE"
    elif command -v wget >/dev/null 2>&1; then
      wget -O "$ARCHIVE" "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
    else
      echo "Install curl or wget to download Gradle $GRADLE_VERSION." >&2
      exit 1
    fi
  fi
  if ! command -v unzip >/dev/null 2>&1; then
    echo "Install unzip to extract Gradle $GRADLE_VERSION." >&2
    exit 1
  fi
  unzip -q -o "$ARCHIVE" -d "$GRADLE_HOME_BASE"
fi
exec "$GRADLE_BIN" "$@"
