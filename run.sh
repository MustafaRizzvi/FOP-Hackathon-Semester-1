#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mkdir -p build/classes
javac --release 25 -encoding UTF-8 -d build/classes -sourcepath src/main/java src/main/java/campus/Main.java
jar --create --file build/campus-lunch-budget.jar --main-class campus.Main -C build/classes .
case "${1:-}" in
  build) exit 0 ;;
  test)
    mkdir -p build/tests
   javac --release 25 -encoding UTF-8 -cp build/classes -d build/tests src/test/java/campus/Acceptance.java src/test/java/campus/StorageChecks.java
java -cp build/classes:build/tests campus.Acceptance
java -cp build/classes:build/tests campus.StorageChecks
exit 0 ;;
  *) exec java -jar build/campus-lunch-budget.jar "$@" ;;
esac
