@echo off
chcp 65001 >nul
setlocal EnableExtensions EnableDelayedExpansion

rem ============================================================
rem   KAMAY - Video 4 (vertical 1080x1920) - Render en GitHub Actions
rem
rem   Uso:
rem     render-video4.bat                  sube los cambios y renderiza (looks, 60fps)
rem     render-video4.bat delivery 60      elige calidad y fps
rem     render-video4.bat --dry-run        muestra que haria, sin tocar nada
rem
rem   No renderiza en tu PC: el workflow .github/workflows/render-video4.yml
rem   lo hace en la nube y al final baja el MP4 a video4\renders.
rem ============================================================

pushd "%~dp0.." >nul 2>&1
if errorlevel 1 (
    echo [ERROR] No se pudo abrir la carpeta del repositorio.
    pause
    exit /b 1
)
set "REPO_ROOT=%CD%"

rem ---------- argumentos ----------
set "QUALITY="
set "FPSV="
set "DRYRUN="

:PARSE
if "%~1"=="" goto :PARSED
if /i "%~1"=="--dry-run" (
    set "DRYRUN=1"
    shift
    goto :PARSE
)
if not defined QUALITY (
    set "QUALITY=%~1"
    shift
    goto :PARSE
)
if not defined FPSV (
    set "FPSV=%~1"
    shift
    goto :PARSE
)
shift
goto :PARSE
:PARSED

if defined QUALITY (
    set "VALID=0"
    for %%Q in (high delivery looks draft) do if /i "%QUALITY%"=="%%Q" set "VALID=1"
    if "!VALID!"=="0" (
        echo [ERROR] Calidad no valida: %QUALITY%
        echo         Usa: high ^| delivery ^| looks ^| draft
        popd & pause & exit /b 1
    )
)
if defined FPSV (
    if not "%FPSV%"=="30" if not "%FPSV%"=="60" (
        echo [ERROR] FPS no valido: %FPSV%
        echo         Usa: 30 ^| 60
        popd & pause & exit /b 1
    )
)
if not defined QUALITY set "QUALITY=looks"
if not defined FPSV set "FPSV=60"

rem Con calidad/fps personalizados se usa workflow_dispatch, y el commit lleva
rem [skip ci] para que el push no dispare un segundo render.
set "SKIP_CI= [skip ci]"
if /i "%QUALITY%"=="looks" if /i "%FPSV%"=="60" set "SKIP_CI="

echo ==================================================
echo   KAMAY - Renderizar Video 4 en GitHub Actions
echo   Carpeta: %REPO_ROOT%
echo   Calidad: %QUALITY%  ^|  FPS: %FPSV%
if defined DRYRUN echo   MODO: simulacion ^(--dry-run^), no se modifica nada
echo ==================================================
echo.

rem ---------- preflight ----------
where git >nul 2>&1
if errorlevel 1 (
    echo [ERROR] Git no esta instalado o no esta en el PATH.
    popd & pause & exit /b 1
)

where gh >nul 2>&1
if errorlevel 1 (
    echo [ERROR] GitHub CLI ^(gh^) no esta instalado.
    echo         Instala con: winget install GitHub.cli
    popd & pause & exit /b 1
)

gh auth status >nul 2>&1
if errorlevel 1 (
    echo [ERROR] GitHub CLI no tiene sesion iniciada.
    echo         Ejecuta: gh auth login
    popd & pause & exit /b 1
)

if not exist ".git" (
    echo [ERROR] Esta carpeta no tiene repositorio Git configurado.
    echo         Ejecuta primero subir-a-github.bat.
    popd & pause & exit /b 1
)

if not exist "descargar-video.ps1" (
    echo [ERROR] Falta descargar-video.ps1 en la raiz del repositorio.
    popd & pause & exit /b 1
)

if not exist "video4\index.html" (
    echo [ERROR] No se encontro video4\index.html.
    popd & pause & exit /b 1
)

if not exist "video4\assets\audio\narracion.mp3" (
    echo [ERROR] Falta video4\assets\audio\narracion.mp3.
    popd & pause & exit /b 1
)

if not exist ".github\workflows\render-video4.yml" (
    echo [ERROR] Falta .github\workflows\render-video4.yml.
    popd & pause & exit /b 1
)

set "FORCE_RENDER=0"
if not "%SKIP_CI%"=="" set "FORCE_RENDER=1"

rem ---------- rama y estado remoto ----------
set "CUR_BRANCH="
for /f "delims=" %%B in ('git rev-parse --abbrev-ref HEAD 2^>nul') do set "CUR_BRANCH=%%B"
if "%CUR_BRANCH%"=="" set "CUR_BRANCH=main"

set "PREV_REMOTE_SHA="
for /f "delims=" %%R in ('git rev-parse "origin/%CUR_BRANCH%" 2^>nul') do set "PREV_REMOTE_SHA=%%R"

set "NOW_TS="
for /f "delims=" %%T in ('powershell -NoProfile -Command "Get-Date -Format yyyy-MM-dd_HH-mm"') do set "NOW_TS=%%T"

set "COMMIT_MSG=Render video 4 KAMAY (!NOW_TS!)!SKIP_CI!"

rem ---------- simulacion ----------
if defined DRYRUN (
    echo [DRY-RUN] Rama: %CUR_BRANCH%   ^(origin: %PREV_REMOTE_SHA%^)
    echo [DRY-RUN] Archivos que se prepararian:
    echo           video4
    echo           .github/workflows/render-video4.yml
    echo [DRY-RUN] Mensaje de commit: "%COMMIT_MSG%"
    echo [DRY-RUN] Subida: git push -u origin "%CUR_BRANCH%"
    if "%FORCE_RENDER%"=="1" (
        echo [DRY-RUN] Render manual:
        echo           descargar-video.ps1 -Dispatch -Branch "%CUR_BRANCH%" -Workflow render-video4.yml -OutDir video4\renders -Quality %QUALITY% -Fps %FPSV%
    ) else (
        echo [DRY-RUN] Render por push:
        echo           descargar-video.ps1 -Sha ^<HEAD^> -Branch "%CUR_BRANCH%" -Workflow render-video4.yml -OutDir video4\renders
    )
    echo.
    echo [OK] Simulacion terminada. Nada se ha modificado.
    popd
    endlocal
    exit /b 0
)

rem ---------- token de la cuenta duena del repo (si gh tiene varias) ----------
for /f "delims=" %%T in ('powershell -NoProfile -ExecutionPolicy Bypass -File "%REPO_ROOT%\descargar-video.ps1" -PrintToken') do (
    set "GH_TOKEN=%%T"
)

gh auth setup-git >nul 2>&1

echo [1/4] Preparando archivos del video 4...
git add -- video4 .github/workflows/render-video4.yml
if errorlevel 1 (
    echo [ERROR] No se pudieron preparar los archivos con Git.
    popd & pause & exit /b 1
)

git diff --cached --quiet
if errorlevel 1 goto :COMMIT_CHANGES

echo No hay cambios nuevos pendientes de commit en video4.
goto :PUSH_IF_NEEDED

:COMMIT_CHANGES
echo [2/4] Creando commit: "%COMMIT_MSG%"
git commit -m "%COMMIT_MSG%"
if errorlevel 1 (
    echo [ERROR] No se pudo crear el commit. Revisa git config user.name / user.email.
    popd & pause & exit /b 1
)

:PUSH_IF_NEEDED
set "HEAD_SHA="
for /f "delims=" %%H in ('git rev-parse HEAD 2^>nul') do set "HEAD_SHA=%%H"

if "%HEAD_SHA%"=="%PREV_REMOTE_SHA%" goto :SYNCED

echo [3/4] Subiendo cambios a GitHub ^(rama: %CUR_BRANCH%^)...
git push -u origin "%CUR_BRANCH%"
if not errorlevel 1 goto :PUSHED

echo.
echo [AVISO] El servidor tenia cambios mas recientes. Sincronizando...
git pull --rebase --autostash origin "%CUR_BRANCH%"
if errorlevel 1 (
    echo [ERROR] Hubo un conflicto al sincronizar con GitHub. Resuelvelo manualmente.
    popd & pause & exit /b 1
)

git push -u origin "%CUR_BRANCH%"
if errorlevel 1 (
    echo [ERROR] No se pudo subir a GitHub.
    popd & pause & exit /b 1
)

:PUSHED
for /f "delims=" %%H in ('git rev-parse HEAD 2^>nul') do set "HEAD_SHA=%%H"
if "%FORCE_RENDER%"=="1" goto :START_MANUAL_RENDER
echo.
echo [4/4] Renderizando en GitHub Actions y descargando el MP4...
powershell -NoProfile -ExecutionPolicy Bypass -File "%REPO_ROOT%\descargar-video.ps1" -Sha "%HEAD_SHA%" -Branch "%CUR_BRANCH%" -Workflow "render-video4.yml" -OutDir "video4\renders" -Quality "%QUALITY%" -Fps "%FPSV%"
goto :AFTER_DOWNLOAD

:SYNCED
echo [3/4] El repositorio ya esta sincronizado con GitHub.
if "%FORCE_RENDER%"=="1" goto :START_MANUAL_RENDER
echo [3/4] No hay cambios nuevos. Bajando el ultimo render correcto...
powershell -NoProfile -ExecutionPolicy Bypass -File "%REPO_ROOT%\descargar-video.ps1" -Latest -Workflow "render-video4.yml" -OutDir "video4\renders"
goto :AFTER_DOWNLOAD

:START_MANUAL_RENDER
echo.
echo [4/4] Lanzando render manual en GitHub Actions (%QUALITY%, %FPSV% fps^)...
powershell -NoProfile -ExecutionPolicy Bypass -File "%REPO_ROOT%\descargar-video.ps1" -Dispatch -Branch "%CUR_BRANCH%" -Workflow "render-video4.yml" -OutDir "video4\renders" -Quality "%QUALITY%" -Fps "%FPSV%"

:AFTER_DOWNLOAD
if errorlevel 1 (
    echo.
    echo [AVISO] No se pudo completar el renderizado o la descarga del video.
    echo         Revisa las Actions del repositorio en GitHub.
    popd & pause & exit /b 1
)

echo.
echo Listo. El MP4 esta en video4\renders
popd
endlocal
pause
exit /b 0
