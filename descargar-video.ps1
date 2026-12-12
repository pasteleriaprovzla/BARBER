param(
    [string]$Sha = "",
    [string]$Branch = "main",
    [string]$OutDir = "video-kamay\renders",
    [string]$Workflow = "render-video.yml",
    [switch]$Dispatch,
    [string]$Quality = "high",
    [string]$Fps = "60",
    [switch]$PrintToken,
    [switch]$CheckPushTrigger,
    [string]$BaseSha = "",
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
        "FFmpeg|Chromium" { return "Instalando FFmpeg y Chromium" }
        "Prepare Hyperframes|browser ensure" { return "Preparando navegador Hyperframes" }
        "Render MP4" { return "Renderizando video MP4" }
        "Upload Video" { return "Subiendo artefacto MP4" }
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

function Get-RepoOwnerToken {
    param([string]$RepoPath)
    $remoteUrl = (& git -C $RepoPath remote get-url origin 2>$null)
    if ([string]::IsNullOrWhiteSpace($remoteUrl)) {
        return $null
    }
    if ($remoteUrl -match "(?:github\.com[:/])([^/]+)/([^/.]+?)(?:\.git)?$") {
        $owner = $Matches[1]
        $repo = $Matches[2]
        $canPush = (& gh api "repos/$owner/$repo" --jq ".permissions.push" 2>$null)
        if ("$canPush".Trim() -ne "true") {
            $ownerToken = (& gh auth token -u $owner 2>$null)
            if ($LASTEXITCODE -eq 0 -and -not [string]::IsNullOrWhiteSpace($ownerToken)) {
                return [pscustomobject]@{ Owner = $owner; Token = $ownerToken.Trim() }
            }
        }
    }
    return $null
}

function Ensure-RepoGhToken {
    param([string]$RepoPath)
    if (-not [string]::IsNullOrWhiteSpace($env:GH_TOKEN)) {
        return
    }
    $resolved = Get-RepoOwnerToken -RepoPath $RepoPath
    if ($resolved) {
        $env:GH_TOKEN = $resolved.Token
        Write-Host " [INFO] Usando cuenta GitHub '$($resolved.Owner)' para este repositorio." -ForegroundColor DarkCyan
    }
}

$repoRootEarly = Split-Path -Parent $MyInvocation.MyCommand.Path

if ($PrintToken) {
    $resolved = Get-RepoOwnerToken -RepoPath $repoRootEarly
    if ($resolved) {
        Write-Output $resolved.Token
    }
    exit 0
}

if ($CheckPushTrigger) {
    if (-not [string]::IsNullOrWhiteSpace($BaseSha)) {
        $changed = & git -C $repoRootEarly diff --name-only $BaseSha HEAD 2>$null
    } else {
        $changed = & git -C $repoRootEarly diff-tree --no-commit-id --name-only -r HEAD 2>$null
    }
    $matched = @($changed | Where-Object { $_ -like "video-kamay/*" -or $_ -eq ".github/workflows/render-video.yml" })
    if ($matched.Count -gt 0) {
        Write-Output "1"
    } else {
        Write-Output "0"
    }
    exit 0
}

function Start-WorkflowDispatchRun {
    param(
        [string]$WorkflowFile,
        [string]$TargetBranch,
        [string]$TargetQuality,
        [string]$TargetFps,
        [datetime]$TimerStart,
        [string[]]$SpinnerFrames,
        [ref]$FrameIndexRef
    )

    $dispatchTime = (Get-Date).ToUniversalTime().AddSeconds(-10)
    $dispatchOut = & gh workflow run $WorkflowFile --ref $TargetBranch -f "quality=$TargetQuality" -f "fps=$TargetFps" 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Host ""
        Write-Host "[ERROR] No se pudo iniciar el renderizado en GitHub Actions." -ForegroundColor Red
        $dispatchOut | ForEach-Object { Write-Host "        $_" }
        return $null
    }

    $limitSec = 45
    $pollStart = Get-Date
    while (((Get-Date) - $pollStart).TotalSeconds -lt $limitSec) {
        $runs = Get-RunJson -GhArgs @("run", "list", "--workflow", $WorkflowFile, "--branch", $TargetBranch, "--event", "workflow_dispatch", "--limit", "5", "--json", "databaseId,status,conclusion,createdAt,number,url")
        if ($runs) {
            foreach ($r in $runs) {
                try {
                    $created = [datetime]::Parse($r.createdAt).ToUniversalTime()
                    if ($created -ge $dispatchTime) {
                        return $r
                    }
                } catch {}
            }
        }
        for ($k = 0; $k -lt 8; $k++) {
            $elapsed = Format-Elapsed -Start $TimerStart
            $f = $SpinnerFrames[$FrameIndexRef.Value % $SpinnerFrames.Count]
            $FrameIndexRef.Value++
            Write-InlineProgress " [$f] Esperando que GitHub Actions inicie el renderizado... ($elapsed)"
            Start-Sleep -Milliseconds 250
        }
    }
    return $null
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
Ensure-RepoGhToken -RepoPath $repoRoot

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
Write-Host "[5/6] Esperando renderizado del video en GitHub Actions (calidad: $Quality, ${Fps}fps)..." -ForegroundColor Cyan

if ($Dispatch) {
    $run = Start-WorkflowDispatchRun -WorkflowFile $Workflow -TargetBranch $Branch -TargetQuality $Quality -TargetFps $Fps -TimerStart $startTime -SpinnerFrames $frames -FrameIndexRef ([ref]$frameIdx)
} else {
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
        for ($k = 0; $k -lt 8; $k++) {
            $elapsed = Format-Elapsed -Start $startTime
            $f = $frames[$frameIdx % $frames.Count]
            $frameIdx++
            Write-InlineProgress " [$f] Esperando que GitHub Actions inicie el renderizado... ($elapsed)"
            Start-Sleep -Milliseconds 250
        }
    }

    if (-not $run) {
        Write-InlineProgress ""
        Write-Host ""
        Write-Host "[AVISO] No se inicio automaticamente por push. Lanzando render manual (workflow_dispatch)..." -ForegroundColor Yellow
        $run = Start-WorkflowDispatchRun -WorkflowFile $Workflow -TargetBranch $Branch -TargetQuality $Quality -TargetFps $Fps -TimerStart $startTime -SpinnerFrames $frames -FrameIndexRef ([ref]$frameIdx)
    }
}

if (-not $run) {
    Write-InlineProgress ""
    Write-Host ""
    Write-Host "[ERROR] No se pudo localizar ni iniciar el workflow '$Workflow' en GitHub Actions." -ForegroundColor Red
    Write-Host "        Verifica que .github/workflows/$Workflow exista en la rama '$Branch' en GitHub."
    exit 1
}

$runId = [string]$run.databaseId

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
        $totalSteps = [Math]::Max($steps.Count, 7)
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

    for ($tick = 0; $tick -lt 14; $tick++) {
        $elapsed = Format-Elapsed -Start $startTime
        $f = $frames[$frameIdx % $frames.Count]
        $frameIdx++
        Write-InlineProgress " [$f] Renderizando #$($run.number) [$bar] $pct% ($elapsed) | $stepText"
        Start-Sleep -Milliseconds 250
    }
}

$totalElapsed = Format-Elapsed -Start $startTime
Write-InlineProgress " [OK] Renderizado #$($run.number) finalizado en $totalElapsed (estado: $($run.conclusion))"
Write-Host ""

if ($run.conclusion -ne "success") {
    Write-Host "[ERROR] El renderizado fallo ($($run.conclusion)). Revisa los detalles en:" -ForegroundColor Red
    Write-Host "        $($run.url)"
    exit 1
}

Write-Host ""
Write-Host "[6/6] Descargando video MP4 desde artefactos..." -ForegroundColor Cyan

$tmpDir = Join-Path $OutDir ("_tmp_" + $runId)
if (Test-Path $tmpDir) {
    Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
}
New-Item -ItemType Directory -Path $tmpDir -Force | Out-Null

$tokenForJob = $env:GH_TOKEN
$dlJob = Start-Job -ScriptBlock {
    param($repoDir, $id, $dest, $ghTok)
    if (-not [string]::IsNullOrWhiteSpace($ghTok)) {
        $env:GH_TOKEN = $ghTok
    }
    Set-Location $repoDir
    $out = & gh run download $id -p "*VIDEO*" -D $dest 2>&1
    [pscustomobject]@{
        Code = $LASTEXITCODE
        Output = @($out | ForEach-Object { "$_" })
    }
} -ArgumentList $repoRoot, $runId, $tmpDir, $tokenForJob

$dlStart = Get-Date
while ($dlJob.State -eq "Running") {
    $elapsed = Format-Elapsed -Start $dlStart
    $f = $frames[$frameIdx % $frames.Count]
    $frameIdx++
    Write-InlineProgress " [$f] Descargando KAMAY-video-v$($run.number).mp4... ($elapsed)"
    Start-Sleep -Milliseconds 200
}

$dlResult = Receive-Job -Job $dlJob | Select-Object -Last 1
Remove-Job -Job $dlJob -Force
$dlExit = if ($dlResult) { $dlResult.Code } else { 1 }

if ($dlExit -ne 0) {
    Write-InlineProgress ""
    Write-Host ""
    Write-Host "[ERROR] No se pudo descargar el video del artefacto." -ForegroundColor Red
    if ($dlResult -and $dlResult.Output) {
        $dlResult.Output | ForEach-Object { Write-Host "        $_" }
    }
    Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    exit 1
}

$mp4File = Get-ChildItem -Path $tmpDir -Filter "*.mp4" -Recurse -File | Select-Object -First 1
if (-not $mp4File) {
    Write-InlineProgress ""
    Write-Host ""
    Write-Host "[ERROR] El artefacto no contenia ningun archivo .mp4." -ForegroundColor Red
    Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    exit 1
}

$finalPath = Join-Path $OutDir $mp4File.Name
Move-Item -Path $mp4File.FullName -Destination $finalPath -Force
Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue

$sizeMb = [Math]::Round(((Get-Item $finalPath).Length / 1MB), 2)
Write-InlineProgress " [OK] Video descargado: $($mp4File.Name) ($sizeMb MB)"
Write-Host ""
Write-Host ""
Write-Host "==================================================" -ForegroundColor Green
Write-Host "  [OK] Video MP4 listo!" -ForegroundColor Green
Write-Host "  Archivo : $finalPath"
Write-Host "  Tamano  : $sizeMb MB"
Write-Host "==================================================" -ForegroundColor Green

if (-not $DryRun) {
    try {
        Start-Process explorer.exe -ArgumentList "/select,`"$finalPath`""
    } catch {}
}
exit 0
