#!/usr/bin/env bash

set -euo pipefail

cd "$(dirname "$0")/.."
REPO_ROOT="$(cd .. && pwd)"

echo ">>> Generating Dart fixtures"
(cd "$REPO_ROOT" && dart run tool/crypto_fixtures.dart)

echo ">>> Running Kotlin crypto interop tests"
JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21}" ./gradlew :shared:crypto:jvmTest :shared:sync:jvmTest --console=plain

echo ">>> Verifying Kotlin output with Dart"
(cd "$REPO_ROOT" && dart run tool/verify_kotlin_crypto.dart)

echo ">>> Crypto interop verified in both directions"
