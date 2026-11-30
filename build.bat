@echo off
chcp 65001 >nul
title SovietCraft Build

rem ================================================================
rem Путь к Gradle. Если перенесёте проект или поставите другой Gradle,
rem отредактируйте эту строку.
rem ================================================================
set GRADLE_BAT=C:\Users\MonkStone\.gradle\wrapper\dists\gradle-8.11.1-bin\bpt9gzteqjrbo1mjrsomdt32c\gradle-8.11.1\bin\gradle.bat

rem Если по указанному пути нет — ищем gradle в PATH
if not exist "%GRADLE_BAT%" (
    echo [ВНИМАНИЕ] Gradle не найден по пути: %GRADLE_BAT%
    where gradle >nul 2>&1
    if errorlevel 1 (
        echo [ОШИБКА] Gradle не найден ни по пути, ни в PATH.
        echo Установите Gradle или укажите правильный путь к gradle.bat в этом файле.
        pause
        exit /b 1
    ) else (
        for /f "tokens=*" %%g in ('where gradle ^| findstr /i "gradle.bat"') do set GRADLE_BAT=%%g
    )
)

echo [INFO] Рабочая папка: %CD%
echo [INFO] Используется Gradle: %GRADLE_BAT%
echo.

rem Запуск очистки и сборки
"%GRADLE_BAT%" clean build --no-daemon -Dorg.gradle.jvmargs=-Xmx2G

if errorlevel 1 (
    echo.
    echo [РЕЗУЛЬТАТ] СБОРКА ЗАВЕРШЕНА С ОШИБКАМИ!
) else (
    echo.
    echo [РЕЗУЛЬТАТ] СБОРКА УСПЕШНАЯ.
    echo Готовые jar-файлы лежат в папке: build\libs\
)

pause