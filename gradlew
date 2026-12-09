#!/bin/sh
# Minimal Gradle bootstrap wrapper for Amir VPN (not the official wrapper script).
# Downloads Gradle 8.7 once and runs it. Android Studio can also open this
# project directly and use its own bundled Gradle instead.
set -e
GRADLE_VERSION="8.7"
GRADLE_USER_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
DIST_DIR="$GRADLE_USER_HOME/wrapper/dists/gradle-$GRADLE_VERSION-bin"
if [ ! -x "$DIST_DIR/gradle-$GRADLE_VERSION/bin/gradle" ]; then
  echo "Downloading Gradle $GRADLE_VERSION..."
  mkdir -p "$DIST_DIR"
  TMP_ZIP="$(mktemp).zip"
  curl -fL -o "$TMP_ZIP" "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
  unzip -q -o "$TMP_ZIP" -d "$DIST_DIR"
  rm -f "$TMP_ZIP"
fi
exec "$DIST_DIR/gradle-$GRADLE_VERSION/bin/gradle" "$@"
