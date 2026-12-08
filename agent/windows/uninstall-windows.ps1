# Ejecutar PowerShell como Administrador.
Unregister-ScheduledTask -TaskName "PowerControlAgent" -Confirm:$false -ErrorAction SilentlyContinue
Remove-NetFirewallRule -DisplayName "POWER CONTROL Agent (Private LAN)" -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force (Join-Path $env:LOCALAPPDATA "PowerControlAgent") -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force (Join-Path $env:APPDATA "power-control-agent") -ErrorAction SilentlyContinue
Write-Host "Agente Windows desinstalado."
