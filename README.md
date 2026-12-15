# POWER CONTROL Mobile

App Android para controlar tus PC desde la red local: apagar, reiniciar, suspender, bloquear y encender por Wake-on-LAN. Cada PC ejecuta un pequeño agente en Python para Linux o Windows.

**[Probar la simulación web](https://martin0588.github.io/power-control-mobile/)**

![Pantalla principal](docs/pantalla.png)

## Características

- Varios equipos guardados en la app, con estado en vivo y nivel de batería (batería solo en Linux)
- Widget de inicio con las acciones principales y confirmación para apagar
- Conexión HTTPS con un certificado propio por equipo, verificado por su huella SHA-256
- App en Java nativo y agente en Python, ambos sin bibliotecas externas

## Cómo funciona

```
App Android ──HTTPS + token──▶ Agente en el PC ──▶ apagar, reiniciar, suspender, bloquear
     └──────── paquete mágico UDP (Wake-on-LAN) ──▶ PC apagado
```

El agente debe estar en ejecución para recibir órdenes. Un PC apagado solo puede encenderse por Wake-on-LAN.

## Instalación

### 1. Agente en Linux

Requiere Python 3, OpenSSL y systemd.

```bash
cd agent/linux
chmod +x install-linux.sh uninstall-linux.sh
./install-linux.sh
```

Comprobar el servicio:

```bash
systemctl --user status power-control-agent
journalctl --user -u power-control-agent -f
```

### 2. Agente en Windows

Requiere Python 3 y OpenSSL. En PowerShell como administrador:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
cd agent\windows
.\install-windows.ps1
```

Crea una tarea programada al iniciar sesión y una regla de firewall limitada a la red privada local.

Al terminar, ambos instaladores muestran la IP, el puerto, el token y la huella del certificado. No compartas el token.

### 3. App Android

Requiere Android 8.0 o superior. Para compilarla hacen falta JDK 17 y Android SDK 35:

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 4. Registrar un PC

| Campo | Valor |
|---|---|
| Nombre | Etiqueta libre |
| IP | IPv4 privada del PC, por ejemplo `192.168.1.20` |
| Puerto | `8765`, salvo que lo hayas cambiado |
| Token | El que muestra el instalador |
| Huella SHA-256 | 64 caracteres hexadecimales, sin dos puntos |
| MAC | Opcional, necesaria para Wake-on-LAN |
| Broadcast | Opcional, por ejemplo `192.168.1.255` |

Pulsa **Guardar** y después **Comprobar**. Conviene reservar la IP del PC en el router.

## Wake-on-LAN

- Actívalo en la BIOS/UEFI y en el controlador de red.
- Usa la MAC del adaptador Ethernet: por Wi-Fi normalmente no funciona.
- En Linux, `ethtool INTERFAZ` debe mostrar `Wake-on: g`.
- En Windows, habilita *Magic Packet* en las propiedades avanzadas del adaptador.

El encendido depende del hardware y no se garantiza en todos los equipos.

## Seguridad

- El agente solo acepta conexiones desde redes privadas y cuatro acciones fijas; no ejecuta comandos arbitrarios.
- La app comprueba la huella exacta del certificado antes de enviar el token.
- No abras el puerto en el router ni uses la app en Wi-Fi públicas.
- Si un token se filtra, borra `config.json`, `cert.pem` y `key.pem` de la carpeta de configuración, reinicia el agente y actualiza los datos en la app.

El proyecto no ha pasado una auditoría de seguridad. Revisa tu red y tus permisos antes de usarlo en equipos críticos.

## Desarrollo

```bash
python3 -m unittest discover -s tests   # pruebas del agente; no ejecutan acciones reales
```

| Carpeta | Contenido |
|---|---|
| `agent/` | Agente e instaladores |
| `android/` | App y widget |
| `tests/` | Pruebas del agente |
