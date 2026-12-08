#!/usr/bin/env bash
set -euo pipefail
SRC="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/agent.py"
DEST="$HOME/.local/share/power-control-agent"
SERVICE_DIR="$HOME/.config/systemd/user"
SUDOERS="/etc/sudoers.d/power-control-agent-$USER"
SYSTEMCTL="$(command -v systemctl)"
mkdir -p "$DEST" "$SERVICE_DIR"
install -m 0755 "$SRC" "$DEST/agent.py"
if ! command -v openssl >/dev/null 2>&1; then
  echo "Falta OpenSSL. Instálalo con: sudo apt install openssl"
  exit 1
fi
python3 "$DEST/agent.py" --init

cat > "$SERVICE_DIR/power-control-agent.service" <<EOF
[Unit]
Description=POWER CONTROL Agent (LAN)
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
ExecStart=/usr/bin/python3 %h/.local/share/power-control-agent/agent.py
Restart=on-failure
RestartSec=3
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=read-only
ReadWritePaths=%h/.config/power-control-agent
ProtectKernelTunables=true
ProtectKernelModules=true
ProtectControlGroups=true

[Install]
WantedBy=default.target
EOF

systemctl --user daemon-reload
systemctl --user enable --now power-control-agent.service
echo
echo "AGENTE INSTALADO. Datos de conexión:"
python3 "$DEST/agent.py" --init
echo "Estado: systemctl --user status power-control-agent"
echo "Logs: journalctl --user -u power-control-agent -f"
echo "Desinstalación: bash uninstall-linux.sh"
