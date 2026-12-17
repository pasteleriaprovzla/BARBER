@echo off
title KAMAY Admin - QR privado
setlocal
set "PSModulePath=%SystemRoot%\System32\WindowsPowerShell\v1.0\Modules"
"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; $d=Join-Path $env:USERPROFILE '.kamay\admin\qr'; if([BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([IO.File]::ReadAllBytes($d+'\zxing.jar'))).Replace('-','') -ne '71de5d89341b5fcf5dd89da7f44e84d825d0e084cdf3ec77c9abe26b0f0ceb13'){exit 1}; $key=[Net.NetworkCredential]::new('',(Get-Content -LiteralPath (Join-Path $env:USERPROFILE '.kamay\admin\acceso.dpapi') -Raw | ConvertTo-SecureString)).Password; $key | & (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr\bin\java.exe') '-Xmx72m' -cp ($d+';'+$d+'\zxing.jar') com.kamay.admin.DesktopQr; if($LASTEXITCODE -ne 0){exit 1}"
if errorlevel 1 (
  echo No se pudo abrir el QR. Usa tu sesion de Windows y verifica la instalacion de KAMAY Admin.
  pause
)
