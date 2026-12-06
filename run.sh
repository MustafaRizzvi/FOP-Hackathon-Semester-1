#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mkdir -p build/classes
javac --release 25 -encoding UTF-8 -d build/classes -sourcepath src/main/java src/main/java/campus/Main.java src/main/java/campus/service/Accounts.java
jar --create --file build/campus-lunch-budget.jar --main-class campus.Main -C build/classes . -C src/main/resources .
case "${1:-}" in
  build) exit 0 ;;
  test)
    mkdir -p build/tests
    javac --release 25 -encoding UTF-8 -cp build/classes -d build/tests src/test/java/campus/Acceptance.java src/test/java/campus/StorageChecks.java src/test/java/campus/AccountChecks.java
    case "$(uname -s)" in
      MSYS*|MINGW*|CYGWIN*) test_classpath='build/classes;build/tests' ;;
      *) test_classpath='build/classes:build/tests' ;;
    esac
    java -cp "$test_classpath" campus.Acceptance
    java -cp "$test_classpath" campus.StorageChecks
    java -cp "$test_classpath" campus.AccountChecks ;;
  *) exec java -jar build/campus-lunch-budget.jar "$@" ;;
esac
