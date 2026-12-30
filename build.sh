#!/usr/bin/env bash
# Builds Len-Den-Register.apk with Gradle (Android Gradle Plugin +
# Firebase). Works on GitHub Actions (ANDROID_HOME/JAVA_HOME set) and
# locally (toolchain under ~/workspace/tools).
#
# No Gradle wrapper jar is committed (binary files cannot be pushed as
# text), so this script downloads a pinned Gradle distribution once and
# caches it OUTSIDE the repository, then runs assembleRelease.
set -euo pipefail
cd "$(dirname "$0")"

GRADLE_VERSION="8.7"
APK="Len-Den-Register.apk"

if [ -z "${ANDROID_HOME:-}" ]; then
  TOOLS="${TOOLS:-$HOME/workspace/tools}"
  export ANDROID_HOME="$TOOLS/android-sdk"
  export JAVA_HOME="${JAVA_HOME:-$TOOLS/jdk17}"
fi
export PATH="$JAVA_HOME/bin:$PATH"

# Gradle needs to know where the SDK is.
echo "sdk.dir=$ANDROID_HOME" > local.properties

# Stable signing key (debug-grade, committed base64-encoded so every
# build everywhere produces the same signature / SHA-1).
if [ ! -f signing.keystore ]; then
  base64 -d signing.keystore.b64 > signing.keystore
fi

# App logo: PNG densities are stored base64-encoded as text
# (logo-base64/*.b64) because only text files can be pushed to GitHub.
# Decode them into res/ before building. The artwork is deep emerald
# with a gold Kashmiri traam arc, open register book, chinar leaf,
# rupee coin (clean logo, no text).
mkdir -p res/mipmap-mdpi res/mipmap-hdpi res/mipmap-xhdpi \
         res/mipmap-xxhdpi res/mipmap-xxxhdpi res/drawable-xxxhdpi
base64 -d logo-base64/ic_launcher_mdpi.b64    > res/mipmap-mdpi/ic_launcher.png
base64 -d logo-base64/ic_launcher_hdpi.b64    > res/mipmap-hdpi/ic_launcher.png
base64 -d logo-base64/ic_launcher_xhdpi.b64   > res/mipmap-xhdpi/ic_launcher.png
base64 -d logo-base64/ic_launcher_xxhdpi.b64  > res/mipmap-xxhdpi/ic_launcher.png
base64 -d logo-base64/ic_launcher_xxxhdpi.b64 > res/mipmap-xxxhdpi/ic_launcher.png
cat logo-base64/ic_launcher_foreground.b64.part-* | base64 -d > res/drawable-xxxhdpi/ic_launcher_foreground.png
for d in mdpi hdpi xhdpi xxhdpi xxxhdpi; do
  cp "res/mipmap-$d/ic_launcher.png" "res/mipmap-$d/ic_launcher_round.png"
done

# Find or download Gradle.
if command -v gradle >/dev/null 2>&1; then
  GRADLE="gradle"
else
  CACHE="${GRADLE_CACHE:-$HOME/.cache/len-den-register-gradle}"
  GRADLE_HOME="$CACHE/gradle-$GRADLE_VERSION"
  if [ ! -x "$GRADLE_HOME/bin/gradle" ]; then
    mkdir -p "$CACHE"
    echo "== downloading Gradle $GRADLE_VERSION =="
    curl -fL --retry 3 -o "$CACHE/gradle.zip" \
      "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip"
    unzip -q -o "$CACHE/gradle.zip" -d "$CACHE"
    rm -f "$CACHE/gradle.zip"
  fi
  GRADLE="$GRADLE_HOME/bin/gradle"
fi

# Some environments route traffic through a proxy that curl reads from
# the environment but Gradle does not. Translate it into Gradle's
# systemProp proxy settings in ~/.gradle/gradle.properties (outside the
# repo, credentials never printed or committed) so dependency
# downloads work locally; in CI there is usually no proxy and this is
# skipped.
if [ -n "${https_proxy:-${HTTPS_PROXY:-}}" ]; then
  PROXY_URL="${https_proxy:-$HTTPS_PROXY}"
  PROXY_HOST="$(echo "$PROXY_URL" | sed -E 's#^[a-z]+://([^/@]*@)?([^:/]+).*#\2#')"
  PROXY_PORT="$(echo "$PROXY_URL" | sed -E 's#^[a-z]+://([^/@]*@)?[^:/]+:([0-9]+).*#\2#')"
  PROXY_USER="$(echo "$PROXY_URL" | sed -nE 's#^[a-z]+://([^:@/]+):[^@/]*@.*#\1#p')"
  PROXY_PASS="$(echo "$PROXY_URL" | sed -nE 's#^[a-z]+://[^:@/]+:([^@/]*)@.*#\1#p')"
  if [ -n "$PROXY_HOST" ] && [ -n "$PROXY_PORT" ]; then
    mkdir -p "$HOME/.gradle"
    {
      echo "systemProp.http.proxyHost=$PROXY_HOST"
      echo "systemProp.http.proxyPort=$PROXY_PORT"
      echo "systemProp.https.proxyHost=$PROXY_HOST"
      echo "systemProp.https.proxyPort=$PROXY_PORT"
      if [ -n "$PROXY_USER" ]; then
        echo "systemProp.http.proxyUser=$PROXY_USER"
        echo "systemProp.http.proxyPassword=$PROXY_PASS"
        echo "systemProp.https.proxyUser=$PROXY_USER"
        echo "systemProp.https.proxyPassword=$PROXY_PASS"
      fi
    } > "$HOME/.gradle/gradle.properties"
    chmod 600 "$HOME/.gradle/gradle.properties" || true
  fi
fi

echo "== gradle assembleRelease =="
GRADLE_USER_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}" GRADLE_OPTS="${GRADLE_OPTS:--Xmx1024m}" "$GRADLE" --no-daemon --console=plain assembleRelease

BUILT="build/outputs/apk/release/len-den-register-release.apk"
if [ ! -f "$BUILT" ]; then
  # Fall back to whatever release APK Gradle produced.
  BUILT="$(find build/outputs/apk/release -name '*.apk' | head -1)"
fi
cp "$BUILT" "$APK"

echo "== verify =="
BT="$ANDROID_HOME/build-tools/34.0.0"
if [ -x "$BT/apksigner" ]; then
  "$BT/apksigner" verify --verbose --print-certs "$APK" | grep -E "Verifies|SHA-1|SHA-256" || true
  "$BT/aapt" dump badging "$APK" | grep -E "package:|sdkVersion|targetSdkVersion|application-label:" || true
  "$BT/aapt" dump permissions "$APK" || true
fi
ls -lh "$APK"
echo "Built $APK"
