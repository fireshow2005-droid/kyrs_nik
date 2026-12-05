#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT"
export PORT="${PORT:-8080}"

TMP_DIR="$ROOT/.tmp"
SQLITE_TMP="$TMP_DIR/sqlite"
mkdir -p "$SQLITE_TMP"

# Prefer local tools if they exist; otherwise use java/mvn from PATH.
if [ -x "$ROOT/.tools/jdk-17.0.21+9/bin/java" ]; then
    export JAVA_HOME="$ROOT/.tools/jdk-17.0.21+9"
    export PATH="$JAVA_HOME/bin:$PATH"
elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    export PATH="$JAVA_HOME/bin:$PATH"
fi

if [ -x "$ROOT/.tools/apache-maven-3.9.9/bin/mvn" ]; then
    MVN="$ROOT/.tools/apache-maven-3.9.9/bin/mvn"
    export MAVEN_OPTS="-Dmaven.repo.local=$ROOT/.tools/m2repo -Djava.io.tmpdir=$TMP_DIR"
else
    MVN="mvn"
    export MAVEN_OPTS="-Djava.io.tmpdir=$TMP_DIR"
fi

if ! command -v java >/dev/null 2>&1; then
    echo "ERROR: Java not found. Install JDK 17 and add java to PATH." >&2
    exit 1
fi

if ! command -v "$MVN" >/dev/null 2>&1; then
    echo "ERROR: Maven not found. Install Maven 3.9+ and add mvn to PATH." >&2
    exit 1
fi

echo
echo "============================================"
echo "  MedZapis - application start"
echo "============================================"
echo "  Java:   $(java -version 2>&1 | head -n 1)"
echo "  Maven:  $MVN"
echo "  DB:     $ROOT/data/app.db"
echo
echo "  Open after start:"
echo "  http://localhost:$PORT"
echo
echo "  Stop: Ctrl+C"
echo "============================================"
echo

rm -f "$ROOT/target/doctor-appointment-1.0.0.jar"
"$MVN" -q -DskipTests package

export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$TMP_DIR -Dorg.sqlite.tmpdir=$SQLITE_TMP"
exec java -jar "$ROOT/target/doctor-appointment-1.0.0.jar"
