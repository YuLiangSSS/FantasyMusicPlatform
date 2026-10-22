@echo off
setlocal
chcp 65001 >nul
set "APK_BUILD_DOUBLE_CLICK=1"
pushd "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-apk.ps1"
set "CODE=%ERRORLEVEL%"
popd
echo.
if "%CODE%"=="0" (
  echo [OK] APK has been built. Output: ..\..\mobile\dist
) else (
  echo [FAIL] Build failed. Log: ..\..\logs\build-apk.log
)
echo.
pause
endlocal
exit /b %CODE%