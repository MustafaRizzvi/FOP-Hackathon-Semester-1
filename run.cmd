@echo off
setlocal
pushd "%~dp0" || exit /b 1
if not exist "build\classes" mkdir "build\classes"
javac --release 25 -encoding UTF-8 -d build\classes -sourcepath src\main\java src\main\java\campus\Main.java src\main\java\campus\service\Accounts.java src\main\java\campus\report\StatementPdfRenderer.java
if errorlevel 1 goto :failed
jar --create --file build\campus-lunch-budget.jar --main-class campus.Main -C build\classes .
if errorlevel 1 goto :failed
if /i "%~1"=="build" goto :done
if /i "%~1"=="test" goto :tests
java -jar build\campus-lunch-budget.jar %*
goto :done
:tests
if not exist "build\tests" mkdir "build\tests"
javac --release 25 --add-modules jdk.httpserver -encoding UTF-8 -cp build\classes -d build\tests src\test\java\campus\Acceptance.java src\test\java\campus\StorageChecks.java src\test\java\campus\AccountChecks.java src\test\java\campus\AccountChatSessionChecks.java src\test\java\campus\ai\ChatInterpreterChecks.java src\test\java\campus\report\StatementPdfChecks.java
if errorlevel 1 goto :failed
java -cp "build\classes;build\tests" campus.Acceptance
if errorlevel 1 goto :done
java -cp "build\classes;build\tests" campus.StorageChecks
if errorlevel 1 goto :done
java -cp "build\classes;build\tests" campus.AccountChecks
if errorlevel 1 goto :done
java --add-modules jdk.httpserver -cp "build\classes;build\tests" campus.ai.ChatInterpreterChecks
if errorlevel 1 goto :done
java --add-modules jdk.httpserver -cp "build\classes;build\tests" campus.AccountChatSessionChecks
if errorlevel 1 goto :done
java -cp "build\classes;build\tests" campus.report.StatementPdfChecks
goto :done
:failed
echo Build failed. Check that java, javac and jar are on PATH and use JDK 25.
popd
exit /b 1
:done
set "result=%errorlevel%"
popd
exit /b %result%
