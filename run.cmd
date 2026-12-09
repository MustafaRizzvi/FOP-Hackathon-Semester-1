@echo off
setlocal
pushd "%~dp0" || exit /b 1
if not exist "build\classes" mkdir "build\classes"
javac --release 25 -encoding UTF-8 -d build\classes -sourcepath src\main\java src\main\java\campus\Main.java
if errorlevel 1 goto :failed
jar --create --file build\campus-lunch-budget.jar --main-class campus.Main -C build\classes . -C src\main\resources .
if errorlevel 1 goto :failed
if /i "%~1"=="build" goto :done
if /i "%~1"=="test" goto :tests
java -jar build\campus-lunch-budget.jar %*
goto :done
:tests
if not exist "build\tests" mkdir "build\tests"
javac --release 25 -encoding UTF-8 -cp build\classes -d build\tests src\test\java\campus\Acceptance.java src\test\java\campus\MealFinderChecks.java src\test\java\campus\ui\OndeweiCartChecks.java src\test\java\campus\ai\ChatActionsChecks.java
if errorlevel 1 goto :failed
java -cp "build\campus-lunch-budget.jar;build\tests" campus.MealFinderChecks
if errorlevel 1 goto :done
java -Djava.awt.headless=true -cp "build\campus-lunch-budget.jar;build\tests" campus.ui.OndeweiCartChecks
if errorlevel 1 goto :done
java -cp "build\campus-lunch-budget.jar;build\tests" campus.ai.ChatActionsChecks
if errorlevel 1 goto :done
java -cp "build\classes;build\tests" campus.Acceptance
goto :done
:failed
echo Build failed. Check that java, javac and jar are on PATH and use JDK 25.
popd
exit /b 1
:done
set "result=%errorlevel%"
popd
exit /b %result%
