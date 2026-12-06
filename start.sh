#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

PORT="${KAVACH_PORT:-8080}"
HOST="${KAVACH_HOST:-127.0.0.1}"
USAGE_FILE="${KAVACH_USAGE_FILE:-}"
CLEAN=false
RUN_TEST=false
NO_BROWSER=false
REBUILD=false

while [[ $# -gt 0 ]]; do
  case "$1" in
    --port) PORT="$2"; shift 2 ;;
    --host) HOST="$2"; shift 2 ;;
    --file) USAGE_FILE="$2"; shift 2 ;;
    --clean) CLEAN=true; shift ;;
    --test) RUN_TEST=true; shift ;;
    --no-browser) NO_BROWSER=true; shift ;;
    --rebuild) REBUILD=true; shift ;;
    *) echo "Unknown option: $1" >&2; exit 1 ;;
  esac
done

URL="http://${HOST}:${PORT}"
JAR="$ROOT/app/build/quarkus-app/quarkus-run.jar"

open_browser() {
  if [[ "$NO_BROWSER" == true ]]; then return; fi
  if command -v xdg-open >/dev/null 2>&1; then xdg-open "$URL" >/dev/null 2>&1 || true
  elif command -v open >/dev/null 2>&1; then open "$URL" >/dev/null 2>&1 || true
  fi
}

if command -v curl >/dev/null 2>&1 && curl -fsS "${URL}/api/health" >/dev/null 2>&1; then
  echo "KoshKavach is already running at ${URL}"
  open_browser
  exit 0
fi

if [[ "$REBUILD" == true || "$RUN_TEST" == true || ! -f "$JAR" ]] || \
   [[ -n "$(find build.gradle.kts settings.gradle.kts gradle.properties core/src app/src -newer "$JAR" 2>/dev/null | head -n 1)" ]]; then
  TASKS=("packageApp")
  if [[ "$RUN_TEST" == true ]]; then
    TASKS=("test" "packageApp")
  fi
  echo "Building KoshKavach (${TASKS[*]})..."
  ./gradlew "${TASKS[@]}" --console=plain
fi

export KAVACH_HOST="$HOST"
export KAVACH_PORT="$PORT"
if [[ "$CLEAN" == true || -n "$USAGE_FILE" ]]; then
  export KAVACH_AUTO_DEMO=false
else
  export KAVACH_AUTO_DEMO=true
fi
if [[ -n "$USAGE_FILE" ]]; then export KAVACH_USAGE_FILE="$USAGE_FILE"; fi

java -Xms256m -Xmx1g -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+AlwaysPreTouch -jar "$JAR" &
PID=$!
trap 'kill "$PID" 2>/dev/null || true' EXIT INT TERM

for _ in $(seq 1 80); do
  if ! kill -0 "$PID" 2>/dev/null; then
    wait "$PID"
    exit $?
  fi
  if command -v curl >/dev/null 2>&1 && curl -fsS "${URL}/api/health" >/dev/null 2>&1; then
    open_browser
    break
  fi
  sleep 0.25
done

wait "$PID"
