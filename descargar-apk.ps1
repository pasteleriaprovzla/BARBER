param(
    [string]$Sha = "",
    [string]$Branch = "main",
    [string]$OutDir = "apk",
    [string]$Workflow = "build-apk.yml",
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

function Write-InlineProgress {
    param([string]$Text)
    $width = 110
    try {
        if ($Host.UI.RawUI.WindowSize.Width -gt 20) {
            $width = $Host.UI.RawUI.WindowSize.Width - 1
        }
    } catch {}
    if ($Text.Length -gt $width) {
        $Text = $Text.Substring(0, $width - 3) + "..."
    }
    Write-Host -NoNewline ("`r" + $Text.PadRight($width))
}

function Format-Elapsed {
    param([datetime]$Start)
    $ts = (Get-Date) - $Start
    return "{0:00}:{1:00}" -f [int][Math]::Floor($ts.TotalMinutes), $ts.Seconds
}

function Translate-StepName {
    param([string]$Name)
    switch -Regex ($Name) {
        "Set up job" { return "Iniciando servidor" }
        "Checkout" { return "Descargando codigo" }
        "Setup Node" { return "Preparando Node.js" }
        "Setup Java" { return "Preparando Java 17" }
        "Android SDK" { return "Licencias Android SDK" }
        "Install npm" { return "Instalando paquetes npm" }
        "Add Android" { return "Creando proyecto Android" }
        "Apply app icons" { return "Aplicando iconos y splash" }
        "edge-to-edge" { return "Configurando pantalla completa" }
        "google-services" { return "Configurando Firebase" }
        "Patch Gradle" { return "Configurando Gradle" }
        "Sync web assets" { return "Sincronizando app web" }
        "gradlew executable" { return "Preparando compilador" }
        "Build Debug APK" { return "Compilando APK Android" }
        "Rename APK" { return "Empaquetando APK" }
        "Upload APK" { return "Subiendo artefacto APK" }
        default {
            if ([string]::IsNullOrWhiteSpace($Name)) { return "En cola..." }
            return $Name
        }
    }
}

function Get-RunJson {
    param([string[]]$GhArgs)
    $raw = & gh @GhArgs 2>$null
    if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($raw)) {
        return $null
    }
    try {
        return ($raw | ConvertFrom-Json)
    } catch {
        return $null
    }
}

if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    Write-Host "[ERROR] GitHub CLI (gh) no esta instalado." -ForegroundColor Red
    Write-Host "        Instala con: winget install GitHub.cli"
    exit 1
}

& gh auth status *> $null
if ($LASTEXITCODE -ne 0) {
    Write-Host "[ERROR] No has iniciado sesion en GitHub CLI (gh auth login)." -ForegroundColor Red
    exit 1
}

$repoRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not [System.IO.Path]::IsPathRooted($OutDir)) {
    $OutDir = Join-Path $repoRoot $OutDir
}
if (-not (Test-Path $OutDir)) {
    New-Item -ItemType Directory -Path $OutDir -Force | Out-Null
}

if ([string]::IsNullOrWhiteSpace($Sha)) {
    $Sha = (& git -C $repoRoot rev-parse HEAD 2>$null).Trim()
}

$frames = @("|", "/", "-", "\")
$frameIdx = 0
$startTime = Get-Date
$run = $null

Write-Host ""
Write-Host "[5/6] Esperando compilacion del APK en GitHub Actions..." -ForegroundColor Cyan

# 1. Buscar la ejecucion asociada al commit recien subido (hasta 45s)
$waitLimitSec = 45
while (((Get-Date) - $startTime).TotalSeconds -lt $waitLimitSec) {
    $runs = Get-RunJson -GhArgs @("run", "list", "--workflow", $Workflow, "--limit", "10", "--json", "databaseId,status,conclusion,headSha,number,url")
    if ($runs) {
        $matched = @($runs | Where-Object { $_.headSha -eq $Sha } | Select-Object -First 1)
        if ($matched.Count -gt 0 -and $matched[0]) {
            $run = $matched[0]
            break
        }
    }
    $elapsed = Format-Elapsed -Start $startTime
    $f = $frames[$frameIdx % $frames.Count]
    $frameIdx++
    Write-InlineProgress " [$f] Esperando que GitHub Actions inicie la compilacion... ($elapsed)"
    Start-Sleep -Milliseconds 300
    if ($frameIdx % 10 -ne 0) {
        # animacion fluida entre consultas cada 3s
        for ($k = 0; $k -lt 8; $k++) {
            $elapsed = Format-Elapsed -Start $startTime
            $f = $frames[$frameIdx % $frames.Count]
            $frameIdx++
            Write-InlineProgress " [$f] Esperando que GitHub Actions inicie la compilacion... ($elapsed)"
            Start-Sleep -Milliseconds 250
        }
    }
}

if (-not $run) {
    Write-InlineProgress ""
    Write-Host ""
    Write-Host "[AVISO] No se inicio una compilacion nueva para este commit (p. ej. sin cambios en la app)." -ForegroundColor Yellow
    $latest = Get-RunJson -GhArgs @("run", "list", "--workflow", $Workflow, "--branch", $Branch, "--limit", "1", "--json", "databaseId,status,conclusion,number,url")
    if (-not $latest -or $latest.Count -eq 0) {
        Write-Host "[ERROR] No se encontraron compilaciones en GitHub Actions." -ForegroundColor Red
        exit 1
    }
    $run = $latest[0]
    Write-Host "        Usando la compilacion mas reciente #$($run.number)..." -ForegroundColor Yellow
}

$runId = [string]$run.databaseId

# 2. Monitorear la compilacion en curso con barra de progreso y spinner
while ($true) {
    $detail = Get-RunJson -GhArgs @("run", "view", $runId, "--json", "status,conclusion,number,url,jobs")
    if ($detail) {
        $run = $detail
    }

    if ($run.status -eq "completed") {
        break
    }

    $stepText = "En cola..."
    $pct = 5
    if ($run.jobs -and $run.jobs.Count -gt 0 -and $run.jobs[0].steps) {
        $steps = @($run.jobs[0].steps | Where-Object { $_.name -notmatch "^Post " -and $_.name -ne "Complete job" })
        $totalSteps = [Math]::Max($steps.Count, 16)
        $doneSteps = @($steps | Where-Object { $_.status -eq "completed" }).Count
        $activeStep = $steps | Where-Object { $_.status -eq "in_progress" } | Select-Object -First 1
        if ($activeStep) {
            $stepText = Translate-StepName -Name $activeStep.name
        } elseif ($doneSteps -gt 0) {
            $stepText = "Finalizando..."
        }
        $pct = [Math]::Min(97, [Math]::Max(5, [int][Math]::Round(($doneSteps / $totalSteps) * 100)))
    }

    $barWidth = 18
    $filled = [int][Math]::Round(($pct / 100) * $barWidth)
    $bar = ("#" * $filled) + ("." * ($barWidth - $filled))

    # Animar spinner suavemente por ~3.5s antes de volver a consultar la API
    for ($tick = 0; $tick -lt 14; $tick++) {
        $elapsed = Format-Elapsed -Start $startTime
        $f = $frames[$frameIdx % $frames.Count]
        $frameIdx++
        Write-InlineProgress " [$f] Compilando #$($run.number) [$bar] $pct% ($elapsed) | $stepText"
        Start-Sleep -Milliseconds 250
    }
}

$totalElapsed = Format-Elapsed -Start $startTime
Write-InlineProgress " [OK] Compilacion #$($run.number) finalizada en $totalElapsed (estado: $($run.conclusion))"
Write-Host ""

if ($run.conclusion -ne "success") {
    Write-Host "[ERROR] La compilacion fallo ($($run.conclusion)). Revisa los detalles en:" -ForegroundColor Red
    Write-Host "        $($run.url)"
    exit 1
}

# 3. Descargar el APK desde el artefacto
Write-Host ""
Write-Host "[6/6] Descargando APK desde artefactos..." -ForegroundColor Cyan

$tmpDir = Join-Path $OutDir ("_tmp_" + $runId)
if (Test-Path $tmpDir) {
    Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
}
New-Item -ItemType Directory -Path $tmpDir -Force | Out-Null

$dlJob = Start-Job -ScriptBlock {
    param($repoDir, $id, $dest)
    Set-Location $repoDir
    $out = & gh run download $id -p "*APK*" -D $dest 2>&1
    [pscustomobject]@{
        Code = $LASTEXITCODE
        Output = @($out | ForEach-Object { "$_" })
    }
} -ArgumentList $repoRoot, $runId, $tmpDir

$dlStart = Get-Date
while ($dlJob.State -eq "Running") {
    $elapsed = Format-Elapsed -Start $dlStart
    $f = $frames[$frameIdx % $frames.Count]
    $frameIdx++
    Write-InlineProgress " [$f] Descargando KAMAY-v$($run.number).apk... ($elapsed)"
    Start-Sleep -Milliseconds 200
}

$dlResult = Receive-Job -Job $dlJob | Select-Object -Last 1
Remove-Job -Job $dlJob -Force
$dlExit = if ($dlResult) { $dlResult.Code } else { 1 }

if ($dlExit -ne 0) {
    Write-InlineProgress ""
    Write-Host ""
    Write-Host "[ERROR] No se pudo descargar el APK del artefacto." -ForegroundColor Red
    if ($dlResult -and $dlResult.Output) {
        $dlResult.Output | ForEach-Object { Write-Host "        $_" }
    }
    Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    exit 1
}

$apkFile = Get-ChildItem -Path $tmpDir -Filter "*.apk" -Recurse -File | Select-Object -First 1
if (-not $apkFile) {
    Write-InlineProgress ""
    Write-Host ""
    Write-Host "[ERROR] El artefacto no contenia ningun archivo .apk." -ForegroundColor Red
    Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    exit 1
}

$finalPath = Join-Path $OutDir $apkFile.Name
Move-Item -Path $apkFile.FullName -Destination $finalPath -Force
Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue

$sizeMb = [Math]::Round(((Get-Item $finalPath).Length / 1MB), 2)
Write-InlineProgress " [OK] APK descargado: $($apkFile.Name) ($sizeMb MB)"
Write-Host ""
Write-Host ""
Write-Host "==================================================" -ForegroundColor Green
Write-Host "  [OK] APK listo para instalar!" -ForegroundColor Green
Write-Host "  Archivo : $finalPath"
Write-Host "  Tamano  : $sizeMb MB"
Write-Host "==================================================" -ForegroundColor Green

if (-not $DryRun) {
    try {
        Start-Process explorer.exe -ArgumentList "/select,`"$finalPath`""
    } catch {}
}
exit 0
