@echo off
chcp 65001 >nul
setlocal EnableExtensions

cd /d "%~dp0"

echo ==================================================
echo   KAMAY - Renderizar Video en GitHub Actions
echo ==================================================
echo.

where git >nul 2>&1
if errorlevel 1 (
    echo [ERROR] Git no esta instalado o no esta en el PATH.
    pause
    exit /b 1
)

where gh >nul 2>&1
if errorlevel 1 (
    echo [ERROR] GitHub CLI ^(gh^) no esta instalado.
    echo         Instala con: winget install GitHub.cli
    pause
    exit /b 1
)

if not exist ".git" (
    echo [ERROR] Esta carpeta no tiene repositorio Git configurado.
    echo         Ejecuta primero subir-a-github.bat.
    pause
    exit /b 1
)

if not exist "video-kamay\index.html" (
    echo [ERROR] No se encontro video-kamay\index.html.
    pause
    exit /b 1
)

for /f "delims=" %%T in ('powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0descargar-video.ps1" -PrintToken') do (
    set "GH_TOKEN=%%T"
)

gh auth setup-git >nul 2>&1

set "CUR_BRANCH="
for /f "delims=" %%B in ('git rev-parse --abbrev-ref HEAD 2^>nul') do set "CUR_BRANCH=%%B"
if "%CUR_BRANCH%"=="" set "CUR_BRANCH=main"

set "PREV_REMOTE_SHA="
for /f "delims=" %%R in ('git rev-parse "origin/%CUR_BRANCH%" 2^>nul') do set "PREV_REMOTE_SHA=%%R"

echo [1/4] Preparando archivos del video y workflow...
git add -- video-kamay .gitignore render-video.bat descargar-video.ps1 .github/workflows/render-video.yml .github/workflows/build-apk.yml
if errorlevel 1 (
    echo [ERROR] No se pudieron preparar los archivos con Git.
    pause
    exit /b 1
)

git diff --cached --quiet
if errorlevel 1 goto :COMMIT_CHANGES

echo No hay cambios nuevos pendientes de commit en video-kamay.
goto :PUSH_IF_NEEDED

:COMMIT_CHANGES
set "NOW_TS="
for /f "delims=" %%T in ('powershell -NoProfile -Command "Get-Date -Format yyyy-MM-dd_HH-mm"') do set "NOW_TS=%%T"
echo [2/4] Creando commit: Render video KAMAY %NOW_TS%
git commit -m "Render video KAMAY (%NOW_TS%)"
if errorlevel 1 (
    echo [ERROR] No se pudo crear el commit. Revisa git config user.name / user.email.
    pause
    exit /b 1
)

:PUSH_IF_NEEDED
set "HEAD_SHA="
for /f "delims=" %%H in ('git rev-parse HEAD 2^>nul') do set "HEAD_SHA=%%H"

if "%HEAD_SHA%"=="%PREV_REMOTE_SHA%" (
    echo [3/4] El repositorio ya esta sincronizado con GitHub.
    goto :START_MANUAL_RENDER
)

echo [3/4] Subiendo cambios a GitHub ^(rama: %CUR_BRANCH%^)...
git push -u origin "%CUR_BRANCH%"
if not errorlevel 1 goto :CHECK_TRIGGER_MODE

echo.
echo [AVISO] El servidor tenia cambios mas recientes. Sincronizando...
git pull --rebase --autostash origin "%CUR_BRANCH%"
if errorlevel 1 (
    echo [ERROR] Hubo un conflicto al sincronizar con GitHub. Resuelvelo manualmente.
    pause
    exit /b 1
)

git push -u origin "%CUR_BRANCH%"
if errorlevel 1 (
    echo [ERROR] No se pudo subir a GitHub.
    pause
    exit /b 1
)

:CHECK_TRIGGER_MODE
for /f "delims=" %%H in ('git rev-parse HEAD 2^>nul') do set "HEAD_SHA=%%H"

set "TRIGGERED_BY_PUSH=0"
for /f "delims=" %%M in ('powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0descargar-video.ps1" -CheckPushTrigger -BaseSha "%PREV_REMOTE_SHA%"') do (
    set "TRIGGERED_BY_PUSH=%%M"
)

if "%TRIGGERED_BY_PUSH%"=="1" (
    echo.
    echo [4/4] Cambios subidos. Monitoreando renderizado automatico...
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0descargar-video.ps1" -Sha "%HEAD_SHA%" -Branch "%CUR_BRANCH%"
    goto :AFTER_DOWNLOAD
)

:START_MANUAL_RENDER
echo.
echo [4/4] Lanzando renderizado manual en GitHub Actions...
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0descargar-video.ps1" -Dispatch -Branch "%CUR_BRANCH%"

:AFTER_DOWNLOAD
if errorlevel 1 (
    echo.
    echo [AVISO] No se pudo completar el renderizado o la descarga del video.
    pause
    exit /b 1
)

echo.
pause
