#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mkdir -p build/classes
javac --release 25 -encoding UTF-8 -d build/classes -sourcepath src/main/java src/main/java/campus/Main.java
jar --create --file build/campus-lunch-budget.jar --main-class campus.Main -C build/classes . -C src/main/resources .
case "${1:-}" in
  build) exit 0 ;;
  test)
    mkdir -p build/tests
    javac --release 25 -encoding UTF-8 -cp build/classes -d build/tests src/test/java/campus/Acceptance.java src/test/java/campus/StorageChecks.java src/test/java/campus/MealFinderChecks.java src/test/java/campus/ui/OndeweiCartChecks.java src/test/java/campus/ai/ChatActionsChecks.java
    java -cp build/campus-lunch-budget.jar:build/tests campus.MealFinderChecks
    java -Djava.awt.headless=true -cp build/campus-lunch-budget.jar:build/tests campus.ui.OndeweiCartChecks
    java -cp build/campus-lunch-budget.jar:build/tests campus.ai.ChatActionsChecks
    java -cp build/classes:build/tests campus.Acceptance
    java -cp build/classes:build/tests campus.StorageChecks ;;
  *) exec java -jar build/campus-lunch-budget.jar "$@" ;;
esac
