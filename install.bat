@echo off
setlocal
set "ADB=F:\devenv\AndroidSdk\platform-tools\adb.exe"
"%ADB%" devices
"%ADB%" install -r "%~dp0dist\刷你个头-1.0.0.apk"
if errorlevel 1 goto failed
echo.
echo [完成] 已在手机上装好「刷你个头」。
goto end

:failed
echo.
echo [失败] 没装上去。先确认手机开了 USB 调试、并在手机上点「允许」。

:end
pause
endlocal
