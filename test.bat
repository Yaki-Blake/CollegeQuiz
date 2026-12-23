@echo off
setlocal
set "PROJECT=%~dp0"
set "JAVA_HOME=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
set "ANDROID_HOME=F:\devenv\AndroidSdk"
set "GRADLE_USER_HOME=F:\devenv\gradle-home"
set "PATH=%ANDROID_HOME%\gradle-8.13\bin;%PATH%"
cd /d "%PROJECT%"

call gradle :app:testDebugUnitTest --console=plain
if errorlevel 1 goto failed
echo.
echo [OK] All unit tests passed.
goto end

:failed
echo.
echo [FAIL] Tests failed. See app\build\reports\tests\testDebugUnitTest\index.html

:end
endlocal