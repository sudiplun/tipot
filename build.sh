#!/usr/bin/env bash

set -euo pipefail

cd "$(dirname "$0")"

ENV_FILE="${ENV_FILE:-../.env}"
BUILD_MODE="release"
TARGET=""
BUILT=""

usage() {
  cat <<EOF
=== ntsapp-kmp build script ===

Usage: ./build.sh <command> [--debug]

Commands:
  android    Build the Android APK
  linux      Build the Linux desktop bundle
  all        Build Linux and Android
  clean      Remove the Gradle build output
  help       Show this message

Options:
  --debug    Build the debug profile instead of release

Environment:
  JAVA_HOME  JDK used by Gradle; defaults to /usr/lib/jvm/java-21
  ENV_FILE   File holding SUPABASE_URL / SUPABASE_KEY
             (default: ../.env)
EOF
}

log() { printf '\n\033[1m>>> %s\033[0m\n' "$*"; }
warn() { printf '\033[33mWarning: %s\033[0m\n' "$*"; }
fail() { printf '\033[31mError: %s\033[0m\n' "$*" >&2; exit 1; }

require_env() {
  if [ -n "${SUPABASE_URL:-}" ] && [ -n "${SUPABASE_KEY:-}" ]; then
    return
  fi
  if [ ! -f "$ENV_FILE" ]; then
    fail "$ENV_FILE not found.
       It holds the Supabase settings that are compiled into the app:
         SUPABASE_URL=https://<project>.supabase.co
         SUPABASE_KEY=<publishable key>
       Create it (it is git ignored) or set SUPABASE_URL and SUPABASE_KEY."
  fi
  grep -q '^SUPABASE_URL=' "$ENV_FILE" || fail "$ENV_FILE has no SUPABASE_URL"
  grep -q '^SUPABASE_KEY=' "$ENV_FILE" || fail "$ENV_FILE has no SUPABASE_KEY"
}

select_java() {
  if [ -z "${JAVA_HOME:-}" ]; then
    if [ -d /usr/lib/jvm/java-21 ]; then
      JAVA_HOME="/usr/lib/jvm/java-21"
    elif command -v java >/dev/null 2>&1; then
      JAVA_HOME="$(dirname "$(dirname "$(command -v java)")")"
    else
      fail "no JDK found - set JAVA_HOME to a JDK 21 installation"
    fi
  fi
  [ -x "$JAVA_HOME/bin/java" ] || fail "$JAVA_HOME/bin/java is missing"
  export JAVA_HOME
}

require_jmods() {
  if [ ! -d "$JAVA_HOME/jmods" ]; then
    fail "$JAVA_HOME has no jmods/ directory, so jlink cannot build the
       Linux bundle. Set JAVA_HOME to a full JDK 21 (Temurin/Adoptium),
       or install the matching java-21-openjdk-jmods package."
  fi
}

build_android() {
  local suffix
  case "$BUILD_MODE" in
    debug) suffix="Debug" ;;
    *) suffix="Release" ;;
  esac
  log "Building Android ($BUILD_MODE)"
  if [ "$BUILD_MODE" = "release" ]; then
    warn "no release signingConfig is configured; the APK is unsigned"
  fi
  ./gradlew ":androidApp:assemble$suffix" --console=plain
  BUILT="$BUILT android"
}

build_linux() {
  log "Building Linux (app image)"
  if [ "$BUILD_MODE" = "debug" ]; then
    warn "Compose Desktop has no debug distributable; building the release runtime"
  fi
  require_jmods
  ./gradlew :composeApp:createDistributable --console=plain
  BUILT="$BUILT linux"
}

clean() {
  log "Cleaning"
  ./gradlew clean --console=plain
}

show_artifacts() {
  local found=0
  local file

  log "Artifacts"

  case " $BUILT " in
  *" linux "*)
    file="composeApp/build/compose/binaries/main/app/notesafe/bin/notesafe"
    if [ -f "$file" ]; then
      found=1
      printf '  %-58s %s\n' "$file" "$(du -h "$file" | cut -f1)"
    fi
    ;;
  esac

  case " $BUILT " in
  *" android "*)
    case "$BUILD_MODE" in
      debug) pattern="androidApp/build/outputs/apk/debug/*.apk" ;;
      *) pattern="androidApp/build/outputs/apk/release/*.apk" ;;
    esac
    for file in $pattern; do
      if [ -f "$file" ]; then
        found=1
        printf '  %-58s %s\n' "$file" "$(du -h "$file" | cut -f1)"
      fi
    done
    ;;
  esac

  if [ "$found" -eq 0 ]; then
    warn "no artifacts found"
    return
  fi

  echo
  case " $BUILT " in
  *" linux "*) echo "  Linux:   composeApp/build/compose/binaries/main/app/notesafe/" ;;
  esac
  case " $BUILT " in
  *" android "*) echo "  Android: androidApp/build/outputs/apk/$BUILD_MODE/" ;;
  esac
}

for arg in "$@"; do
  case "$arg" in
    --debug)
      BUILD_MODE="debug"
      ;;
    --release)
      BUILD_MODE="release"
      ;;
    -h | --help | help)
      usage
      exit 0
      ;;
    android | linux | all | clean)
      TARGET="$arg"
      ;;
    *)
      usage
      fail "unknown command: $arg"
      ;;
  esac
done

if [ -z "$TARGET" ]; then
  usage
  exit 1
fi

select_java

case "$TARGET" in
  clean)
    clean
    ;;
  android)
    require_env
    build_android
    show_artifacts
    ;;
  linux)
    require_env
    build_linux
    show_artifacts
    ;;
  all)
    require_env
    build_linux
    build_android
    show_artifacts
    ;;
esac
