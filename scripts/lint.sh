#!/usr/bin/env bash
# Runs every fast check; needs Java 17+ and Python 3, but not Gradle or the Android SDK. Takes about 10 seconds.
#
# Usage: scripts/lint.sh              check everything
#        scripts/lint.sh --fix        format Kotlin (and scripts/*.py) first, then check
set -euo pipefail
cd "$(dirname "$0")/.."

KTLINT_VERSION=1.8.0
KTLINT_SHA256=369ad2b789f95a011f807e1fcb690ccef80bd7cd014fd139e73ae82dcc0baeab
DETEKT_VERSION=1.23.8
DETEKT_SHA256=3afe89a11120303c73c9bdda3d8fe558dd9070a6937d27819ddc04b275381245
# Google's mirror of Maven Central first, then Central's two official hosts, which often refuse (429) cloud sessions
# and may refuse a busy CI runner for a while.
MAVEN_HOSTS=(
  https://maven-central.storage-download.googleapis.com/maven2
  https://repo1.maven.org/maven2
  https://repo.maven.apache.org/maven2
)
CACHE="${XDG_CACHE_HOME:-$HOME/.cache}/dude-park-lint"

sha256() { if command -v sha256sum >/dev/null; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d' ' -f1; }

# Prints the path of a jar from Maven Central, downloading it the first time and checking its hash.
jar() { # <path on Maven Central> <sha256>
  local file tmp host downloaded=
  file="$CACHE/$(basename "$1")"
  if [ ! -f "$file" ]; then
    mkdir -p "$CACHE"
    tmp="$(mktemp "$CACHE/download.XXXXXX")"
    for host in "${MAVEN_HOSTS[@]}"; do
      if curl -fsSL --retry 3 -o "$tmp" "$host/$1"; then
        downloaded=yes
        break
      fi
    done
    if [ -z "$downloaded" ]; then
      rm -f "$tmp"
      echo "lint: could not download $1" >&2
      return 1
    fi
    if [ "$(sha256 "$tmp")" != "$2" ]; then
      rm -f "$tmp"
      echo "lint: wrong hash for $1" >&2
      return 1
    fi
    mv "$tmp" "$file"
  fi
  echo "$file"
}

KTLINT="$(jar "com/pinterest/ktlint/ktlint-cli/$KTLINT_VERSION/ktlint-cli-$KTLINT_VERSION-all.jar" "$KTLINT_SHA256")"
DETEKT="$(jar "io/gitlab/arturbosch/detekt/detekt-cli/$DETEKT_VERSION/detekt-cli-$DETEKT_VERSION-all.jar" "$DETEKT_SHA256")"

ktlint() { java -jar "$KTLINT" --log-level=error "$@" "app/src/**/*.kt" "*.kts" "app/*.kts"; }
detekt() {
  java -jar "$DETEKT" --build-upon-default-config --config config/detekt/detekt.yml \
    --input app/src/main/java,app/src/test/java "$@"
}
python_lint() {
  if command -v ruff >/dev/null; then ruff check scripts && ruff format --check scripts
  else echo "ruff is not installed; skipped (CI runs it)"; fi
}

case "${1:-}" in
  --fix)
    ktlint -F >/dev/null 2>&1 || true # finishes before the checks read the files; what it can't fix is reported below
    if command -v ruff >/dev/null; then
      ruff check --fix --quiet scripts || true
      ruff format --quiet scripts
    fi
    ;;
  "") ;;
  *) echo "usage: scripts/lint.sh [--fix]" >&2; exit 2 ;;
esac

OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
names=() pids=()
start() { # <name> <command…>: runs it in the background, with its output kept for the end
  local name="$1"
  shift
  "$@" >"$OUT/$name" 2>&1 &
  names+=("$name")
  pids+=("$!")
}
start ktlint ktlint --relative
start detekt detekt
start architecture python3 scripts/check-architecture.py
start test-kinds python3 scripts/check-test-kinds.py
start docs python3 scripts/check-doc-links.py
start ruff python_lint

failed=0
for i in "${!pids[@]}"; do
  if wait "${pids[$i]}"; then
    echo "ok    ${names[$i]}"
    if [ "${names[$i]}" = ruff ]; then grep skipped "$OUT/ruff" || true; fi
  else
    failed=1
    echo "FAIL  ${names[$i]}"
    cat "$OUT/${names[$i]}"
  fi
done
if [ "$failed" = 1 ]; then echo "Format with scripts/lint.sh --fix; fix the rest by hand (docs/development/coding-standards.md)." >&2; fi
exit "$failed"
