@echo off
setlocal
set "PROJECT=%~dp0"
set "JAVA_HOME=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
set "ANDROID_HOME=F:\devenv\AndroidSdk"
set "GRADLE_USER_HOME=F:\devenv\gradle-home"
set "PATH=%ANDROID_HOME%\gradle-8.13\bin;%PATH%"
cd /d "%PROJECT%"
if not exist "%PROJECT%dist" mkdir "%PROJECT%dist"

call gradle :app:assembleRelease --console=plain
if errorlevel 1 goto failed

rem Build the Chinese file name from code points so it works under any code page.
set "APKNAME=[string]([char]0x5237)+[char]0x4F60+[char]0x4E2A+[char]0x5934+'-1.3.0.apk'"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$n=%APKNAME%; Copy-Item -LiteralPath '%PROJECT%app\build\outputs\apk\release\app-release.apk' -Destination (Join-Path '%PROJECT%dist' $n) -Force"
if errorlevel 1 goto nocopy
echo.
powershell -NoProfile -Command "$n=%APKNAME%; $f=Join-Path '%PROJECT%dist' $n; $i=Get-Item -LiteralPath $f; Write-Host ('[OK] ' + $i.FullName); Write-Host ('     ' + $i.Length + ' bytes')"
goto end

:nocopy
echo [FAIL] APK not found: app\build\outputs\apk\release\app-release.apk
goto end

:failed
echo.
echo [FAIL] Build failed. See the log above.

:end
endlocal