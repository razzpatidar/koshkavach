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
DEMO_AUTH="${KAVACH_DEMO_AUTH:-false}"
BACKEND="${KAVACH_BACKEND:-memory}"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --port) PORT="$2"; shift 2 ;;
    --host) HOST="$2"; shift 2 ;;
    --file) USAGE_FILE="$2"; shift 2 ;;
    --clean) CLEAN=true; shift ;;
    --test) RUN_TEST=true; shift ;;
    --no-browser) NO_BROWSER=true; shift ;;
    --rebuild) REBUILD=true; shift ;;
    --demo-auth) DEMO_AUTH=true; shift ;;
    --backend) BACKEND="$2"; shift 2 ;;
    *) echo "Unknown option: $1" >&2; exit 1 ;;
  esac
done

case "$BACKEND" in
  memory|localstack|aws) ;;
  *) echo "Backend must be memory, localstack or aws" >&2; exit 1 ;;
esac
export KAVACH_BACKEND="$BACKEND"
export QUARKUS_PROFILE="$BACKEND"
if [[ "$BACKEND" == memory ]]; then unset KAVACH_AWS_ENDPOINT; fi
if [[ "$BACKEND" == aws ]]; then export AWS_IGNORE_CONFIGURED_ENDPOINT_URLS=true; fi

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

# Select the actual JDK used by both Gradle and the runtime, even when PATH still has Java 21.
JAVA_CMD=""
TASK_JAVA_CANDIDATES=()
if [[ -n "${JAVA_HOME:-}" ]]; then TASK_JAVA_CANDIDATES+=("$JAVA_HOME/bin/java"); fi
if command -v java >/dev/null 2>&1; then TASK_JAVA_CANDIDATES+=("$(command -v java)"); fi
TASK_JAVA_PATTERN='version "25[.\"-]'
for candidate in "${TASK_JAVA_CANDIDATES[@]}" /usr/lib/jvm/*25*/bin/java \
    "$HOME"/.gradle/jdks/*25*/bin/java "$HOME"/.jdks/*25*/bin/java \
    /Library/Java/JavaVirtualMachines/*25*/Contents/Home/bin/java \
    "$HOME"/Library/Java/JavaVirtualMachines/*25*/Contents/Home/bin/java; do
  if [[ -x "$candidate" ]] && task_java_version="$("$candidate" -version 2>&1)" && \
     [[ "$task_java_version" =~ $TASK_JAVA_PATTERN ]]; then
    task_java_home="$("$candidate" -XshowSettings:properties -version 2>&1 | \
      awk '/^[[:space:]]*java.home = / {sub(/^[[:space:]]*java.home = /, ""); print}')"
    if [[ -x "$task_java_home/bin/javac" ]]; then
      export JAVA_HOME="$task_java_home"
      export PATH="$JAVA_HOME/bin:$PATH"
      JAVA_CMD="$JAVA_HOME/bin/java"
      break
    fi
  fi
done
if [[ -z "$JAVA_CMD" ]]; then
  echo "JDK 25 is required. Install it or set JAVA_HOME to a JDK 25 installation." >&2
  exit 1
fi
echo "Using JDK 25: $JAVA_HOME"

if [[ "$REBUILD" == true || "$RUN_TEST" == true || ! -f "$JAR" ]] || \
   [[ -n "$(find build.gradle.kts settings.gradle.kts gradle.properties core/src app/src -newer "$JAR" 2>/dev/null | head -n 1)" ]]; then
  TASKS=("packageApp")
  if [[ "$RUN_TEST" == true ]]; then
    TASKS=("test" "packageApp")
  fi
  echo "Building KoshKavach (${TASKS[*]})..."
  ./gradlew "${TASKS[@]}" --console=plain
fi

export KAVACH_DEMO_AUTH="$DEMO_AUTH"
export KAVACH_HOST="$HOST"
export KAVACH_PORT="$PORT"
if [[ "$CLEAN" == true || -n "$USAGE_FILE" || "$BACKEND" != memory ]]; then
  export KAVACH_AUTO_DEMO=false
else
  export KAVACH_AUTO_DEMO=true
fi
if [[ -n "$USAGE_FILE" ]]; then export KAVACH_USAGE_FILE="$USAGE_FILE"; fi

"$JAVA_CMD" -Xms256m -Xmx1g -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+AlwaysPreTouch -jar "$JAR" &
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
