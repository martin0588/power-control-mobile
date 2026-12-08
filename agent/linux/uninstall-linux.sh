#!/usr/bin/env bash
set -euo pipefail
systemctl --user disable --now power-control-agent.service 2>/dev/null || true
rm -f "$HOME/.config/systemd/user/power-control-agent.service"
systemctl --user daemon-reload
rm -rf "$HOME/.local/share/power-control-agent" "$HOME/.config/power-control-agent"
echo "Agente Linux desinstalado."
