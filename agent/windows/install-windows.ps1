# Ejecutar PowerShell como Administrador.
$ErrorActionPreference = "Stop"
$Source = Join-Path $PSScriptRoot "..\agent.py"
$Dest = Join-Path $env:LOCALAPPDATA "PowerControlAgent"
New-Item -ItemType Directory -Force -Path $Dest | Out-Null
Copy-Item $Source (Join-Path $Dest "agent.py") -Force

if (-not (Get-Command openssl -ErrorAction SilentlyContinue)) {
    Write-Host "No se encontró OpenSSL. Instálalo y vuelve a ejecutar este script." -ForegroundColor Red
    Write-Host "Por ejemplo: winget install ShiningLight.OpenSSL"
    exit 1
}
python (Join-Path $Dest "agent.py") --init

$Python = (Get-Command python).Source
$Action = New-ScheduledTaskAction -Execute $Python -Argument "`"$Dest\agent.py`""
$Trigger = New-ScheduledTaskTrigger -AtLogOn -User $env:USERNAME
$Principal = New-ScheduledTaskPrincipal -UserId $env:USERNAME -LogonType Interactive -RunLevel Highest
$Settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Days 365)
Register-ScheduledTask -TaskName "PowerControlAgent" -Action $Action -Trigger $Trigger -Principal $Principal -Settings $Settings -Force | Out-Null
Start-ScheduledTask -TaskName "PowerControlAgent"

if (-not (Get-NetFirewallRule -DisplayName "POWER CONTROL Agent (Private LAN)" -ErrorAction SilentlyContinue)) {
    New-NetFirewallRule -DisplayName "POWER CONTROL Agent (Private LAN)" -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8765 -RemoteAddress LocalSubnet -Profile Private | Out-Null
}
Write-Host ""
Write-Host "Agente instalado. Tarea: PowerControlAgent" -ForegroundColor Green
Write-Host "Datos de conexión impresos arriba: token y huella SHA-256."
Write-Host "Solo se permite acceso desde el perfil de red privado y subred local."
