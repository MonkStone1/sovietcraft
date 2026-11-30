@echo off
setlocal
cd /d "%~dp0"

set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot"
set "PATH=%JAVA_HOME%\bin;%PATH%"

set "GRADLE=C:\Users\MonkStone\.gradle\wrapper\dists\gradle-8.11.1-bin\bpt9gzteqjrbo1mjrsomdt32c\gradle-8.11.1\bin\gradle.bat"

if not exist "%GRADLE%" (
    echo Gradle not found at %GRADLE%
    pause
    exit /b 1
)

echo Starting SovietCraft (runClient)...
"%GRADLE%" runClient --console=plain
pause