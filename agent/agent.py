#!/usr/bin/env python3
"""
POWER CONTROL AGENT
Cross-platform LAN agent for Linux and Windows.
HTTPS with a per-install self-signed certificate pinned by the Android app.
Only allows: poweroff, reboot, suspend, lock. Wake-on-LAN is sent by the Android app.
"""
from __future__ import annotations
import hashlib, hmac, ipaddress, json, os, platform, secrets, shutil, socket
import ssl, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse

APP = "POWER CONTROL AGENT"
PORT = int(os.environ.get("POWER_CONTROL_PORT", "8765"))
ACTIONS = {"poweroff", "reboot", "suspend", "lock"}

def config_dir() -> Path:
    if os.name == "nt":
        base = Path(os.environ.get("APPDATA", str(Path.home() / "AppData/Roaming")))
    else:
        base = Path(os.environ.get("XDG_CONFIG_HOME", str(Path.home() / ".config")))
    return base / "power-control-agent"

CFG_DIR = config_dir()
CONFIG = CFG_DIR / "config.json"
CERT = CFG_DIR / "cert.pem"
KEY = CFG_DIR / "key.pem"

def private_ip_allowed(value: str) -> bool:
    try:
        ip = ipaddress.ip_address(value.split("%")[0])
        return ip.is_private or ip.is_loopback
    except ValueError:
        return False

def local_ipv4s() -> list[str]:
    found = set()
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ip = info[4][0]
            if private_ip_allowed(ip) and not ip.startswith("127."):
                found.add(ip)
    except OSError:
        pass
    # UDP route probe, no application data is sent.
    for target in ("192.0.2.1", "198.51.100.1"):
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            s.connect((target, 80))
            ip = s.getsockname()[0]
            if private_ip_allowed(ip) and not ip.startswith("127."):
                found.add(ip)
        except OSError:
            pass
        finally:
            s.close()
    return sorted(found)

def cert_fingerprint() -> str:
    der = ssl.PEM_cert_to_DER_cert(CERT.read_text(encoding="ascii"))
    return hashlib.sha256(der).hexdigest()

def init_agent() -> None:
    CFG_DIR.mkdir(parents=True, exist_ok=True)
    if not CONFIG.exists():
        data = {
            "token": secrets.token_urlsafe(48),
            "port": PORT,
            "allowed_networks": ["10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8"],
        }
        CONFIG.write_text(json.dumps(data, indent=2), encoding="utf-8")
        try: os.chmod(CONFIG, 0o600)
        except OSError: pass
    if not CERT.exists() or not KEY.exists():
        openssl = shutil.which("openssl")
        if not openssl:
            raise RuntimeError("OpenSSL no está instalado. Instala OpenSSL y vuelve a ejecutar --init.")
        ips = local_ipv4s()
        san = ["DNS:localhost", "IP:127.0.0.1"] + [f"IP:{x}" for x in ips]
        cmd = [
            openssl, "req", "-x509", "-newkey", "rsa:3072", "-sha256", "-nodes",
            "-keyout", str(KEY), "-out", str(CERT), "-days", "730",
            "-subj", "/CN=PowerControlAgent",
            "-addext", "subjectAltName=" + ",".join(san),
        ]
        subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True)
        try:
            os.chmod(KEY, 0o600)
            os.chmod(CERT, 0o644)
        except OSError:
            pass
    cfg = json.loads(CONFIG.read_text(encoding="utf-8"))
    print("\n=== POWER CONTROL AGENT ===")
    print(f"Configuración: {CFG_DIR}")
    print(f"Puerto: {cfg.get('port', PORT)}")
    print("IPs locales: " + (", ".join(local_ipv4s()) or "No detectadas"))
    print("TOKEN (guárdalo en la app móvil):")
    print(cfg["token"])
    print("HUELLA SHA-256 DEL CERTIFICADO (sin dos puntos):")
    print(cert_fingerprint())
    print("\nNo compartas el token. El agente solo acepta redes privadas y cuatro acciones permitidas.\n")

def battery() -> dict:
    if sys.platform.startswith("linux"):
        for p in Path("/sys/class/power_supply").glob("BAT*"):
            try:
                percent = int((p / "capacity").read_text().strip())
                status = (p / "status").read_text().strip() if (p / "status").exists() else "unknown"
                return {"available": True, "percent": percent, "status": status}
            except (OSError, ValueError):
                pass
    return {"available": False, "percent": None, "status": "No disponible"}

def execute_action(action: str) -> tuple[bool, str]:
    if action not in ACTIONS:
        return False, "Acción no permitida."
    try:
        if sys.platform.startswith("linux"):
            if action in {"poweroff", "reboot", "suspend"}:
                systemctl = shutil.which("systemctl") or "/usr/bin/systemctl"
                result = subprocess.run(
                    [systemctl, action], capture_output=True, text=True,
                    timeout=12, check=False
                )
                if result.returncode == 0:
                    return True, f"Solicitud {action} enviada a systemd-logind."
                detail = (result.stderr or result.stdout or "systemctl rechazó la operación").strip()
                return False, "No se pudo ejecutar la acción: " + detail[:220]

            loginctl = shutil.which("loginctl")
            if not loginctl:
                return False, "No se encontró loginctl."
            uid = str(os.getuid())
            listing = subprocess.run(
                [loginctl, "list-sessions", "--no-legend", "--no-pager"],
                capture_output=True, text=True, timeout=8, check=False
            )
            if listing.returncode != 0:
                return False, "No se pudieron consultar las sesiones activas."
            candidates = []
            for line in listing.stdout.splitlines():
                fields = line.split()
                if len(fields) < 3 or fields[1] != uid:
                    continue
                sid = fields[0]
                props = subprocess.run(
                    [loginctl, "show-session", sid, "-p", "Active", "-p", "Type", "-p", "Name", "-p", "Seat", "--value"],
                    capture_output=True, text=True, timeout=5, check=False
                )
                values = props.stdout.splitlines()
                if len(values) >= 4 and values[0] == "yes" and values[2] == os.environ.get("USER", ""):
                    if values[1] in {"x11", "wayland"}:
                        candidates.append((sid, values[3]))
            candidates.sort(key=lambda item: item[1] != "seat0")
            if not candidates:
                return False, "No se encontró una sesión gráfica activa de este usuario para bloquear."
            sid = candidates[0][0]
            result = subprocess.run(
                [loginctl, "lock-session", sid],
                capture_output=True, text=True, timeout=8, check=False
            )
            if result.returncode == 0:
                return True, "Solicitud de bloqueo enviada a la sesión gráfica."
            detail = (result.stderr or result.stdout or "loginctl rechazó el bloqueo").strip()
            return False, "No se pudo bloquear la sesión: " + detail[:220]

        if os.name == "nt":
            if action == "poweroff":
                subprocess.Popen(["shutdown.exe", "/s", "/t", "5", "/c", "POWER CONTROL"])
            elif action == "reboot":
                subprocess.Popen(["shutdown.exe", "/r", "/t", "5", "/c", "POWER CONTROL"])
            elif action == "suspend":
                ps = (
                    "Add-Type -Name PowerControl -Namespace Native -MemberDefinition "
                    "'[DllImport(\"powrprof.dll\", SetLastError=true)] "
                    "public static extern bool SetSuspendState(bool hibernate, bool forceCritical, bool disableWakeEvent);'; "
                    "[Native.PowerControl]::SetSuspendState($false,$true,$false) | Out-Null"
                )
                subprocess.Popen(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", ps])
            elif action == "lock":
                subprocess.Popen(["rundll32.exe", "user32.dll,LockWorkStation"])
            return True, f"Solicitud {action} enviada a Windows."
        return False, "Sistema operativo no compatible."
    except (OSError, subprocess.TimeoutExpired) as exc:
        return False, f"No se pudo ejecutar la acción: {exc}"

def load_config() -> dict:
    if not CONFIG.exists():
        init_agent()
    return json.loads(CONFIG.read_text(encoding="utf-8"))

class Handler(BaseHTTPRequestHandler):
    server_version = "PowerControlAgent/1.0"
    timeout = 15  # corta conexiones que no envían nada
    def log_message(self, fmt, *args):
        # Do not log Authorization headers or request bodies.
        print(time.strftime("%H:%M:%S"), self.client_address[0], fmt % args)

    def send_json(self, code: int, payload: dict):
        raw = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Connection", "close")
        self.end_headers()
        self.wfile.write(raw)

    def authorized(self) -> bool:
        peer = self.client_address[0]
        if not private_ip_allowed(peer):
            self.send_json(403, {"error": "Solo se permiten conexiones desde redes privadas."})
            return False
        supplied = self.headers.get("Authorization", "")
        expected = "Bearer " + self.server.token
        if not hmac.compare_digest(supplied.encode("utf-8"), expected.encode("utf-8")):
            self.send_json(401, {"error": "Token incorrecto."})
            return False
        return True

    def do_GET(self):
        if urlparse(self.path).path == "/api/status":
            if not self.authorized(): return
            self.send_json(200, {
                "hostname": socket.gethostname(),
                "platform": platform.platform(),
                "battery": battery(),
                "actions": sorted(ACTIONS),
            })
        elif urlparse(self.path).path == "/health":
            self.send_json(200, {"service": "power-control-agent", "ok": True})
        else:
            self.send_json(404, {"error": "Ruta no encontrada."})

    def do_POST(self):
        if urlparse(self.path).path != "/api/action":
            self.send_json(404, {"error": "Ruta no encontrada."})
            return
        if not self.authorized(): return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if length < 2 or length > 1024:
                self.send_json(400, {"error": "Solicitud inválida."}); return
            body = json.loads(self.rfile.read(length))
            action = body.get("action") if isinstance(body, dict) else None
        except (ValueError, json.JSONDecodeError):
            self.send_json(400, {"error": "JSON inválido."}); return
        if not isinstance(action, str) or action not in ACTIONS:
            self.send_json(400, {"error": "Acción no permitida."}); return
        threading.Thread(target=self.delayed_action, args=(action,), daemon=True).start()
        self.send_json(202, {"message": f"Solicitud {action} aceptada."})

    @staticmethod
    def delayed_action(action: str):
        time.sleep(1.5)
        ok, message = execute_action(action)
        print(message)

class Server(ThreadingHTTPServer):
    daemon_threads = True
    allow_reuse_address = True

def serve():
    cfg = load_config()
    port = int(cfg.get("port", PORT))
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(str(CERT), str(KEY))
    server = Server(("0.0.0.0", port), Handler)
    # El saludo TLS se hace en el hilo de cada cliente: uno lento no bloquea a los demás.
    server.socket = context.wrap_socket(
        server.socket, server_side=True, do_handshake_on_connect=False
    )
    server.token = cfg["token"]
    print(f"POWER CONTROL AGENT escuchando en HTTPS puerto {port}")
    print("IPs: " + (", ".join(local_ipv4s()) or "No detectadas"))
    print("Presiona Ctrl+C para detener.")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()

if __name__ == "__main__":
    if "--init" in sys.argv:
        init_agent()
    else:
        serve()
