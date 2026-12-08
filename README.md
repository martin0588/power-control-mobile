# POWER CONTROL MOBILE — MVP LAN

Proyecto para Android + agentes Linux/Windows. Permite registrar varios equipos por IP privada, puerto, token y huella SHA-256 del certificado.

## Qué incluye
- **v1.2.0:** diseño nuevo oscuro y widget de pantalla de inicio (estado en vivo + Encender, Bloquear, Suspender, Reiniciar y Apagar con confirmación). Toca el nombre del widget para elegir qué PC controla.
- App Android nativa (proyecto Android Studio, Java, sin bibliotecas externas).
- Agente Python multiplataforma para Linux y Windows.
- HTTPS con certificado propio por agente y pinning SHA-256 en Android.
- Acciones permitidas: apagar, reiniciar, suspender y bloquear sesión.
- Wake-on-LAN desde Android (requiere MAC, broadcast y soporte BIOS/NIC).
- Lista de múltiples equipos guardada en preferencias privadas Android.

## Arquitectura / límites
Cada PC que se quiera controlar debe tener el agente instalado y ejecutándose para recibir apagado/reinicio/suspensión. Para encender un PC apagado, el teléfono envía un paquete Wake-on-LAN a la MAC; no se puede enviar una orden IP normal a un PC sin energía.
MVP limitado a IPv4 privadas y LAN. No usar desde Wi-Fi pública. No hacer port-forwarding. Para acceso fuera de casa se recomienda VPN tipo Tailscale/WireGuard, pero este MVP no configura Internet ni relay.

## 1. Instalar agente Linux
En el PC Linux, copia la carpeta `agent` y ejecuta:
```bash
cd agent/linux
chmod +x install-linux.sh uninstall-linux.sh
./install-linux.sh
```
Se pedirá sudo para instalar una regla sudoers estrictamente limitada a tres comandos `systemctl`. El servicio de usuario se inicia al iniciar sesión. El instalador genera token y certificado y muestra:
- IP local
- puerto 8765
- token
- huella SHA-256 del certificado

Guarda esos datos en la app Android. No compartas el token.

Comprobar:
```bash
systemctl --user status power-control-agent
journalctl --user -u power-control-agent -f
```

## 2. Instalar agente Windows
Requiere Python 3 y OpenSSL. Abre PowerShell como Administrador:
```powershell
Set-ExecutionPolicy -Scope Process Bypass
cd agent\windows
.\install-windows.ps1
```
Crea una tarea programada elevada al iniciar sesión y una regla de firewall limitada al perfil Private y LocalSubnet. No marques redes públicas como privadas. El agente debe ejecutarse elevado para acciones de energía.
Desinstalar:
```powershell
.\uninstall-windows.ps1
```

## 3. Crear app Android
Abre `android/` con Android Studio. Usa JDK 17 y Android SDK 35. Gradle Plugin 8.6.1.
Conecta un teléfono Android o crea APK:
- Android Studio: Build > Build Bundle(s) / APK(s) > Build APK(s).
- APK de depuración: `android/app/build/outputs/apk/debug/app-debug.apk`.

## 4. Registrar un PC en Android
En la app introduce:
- Nombre: etiqueta libre.
- IP: IPv4 privada del PC, por ejemplo 192.168.1.20.
- Puerto: 8765 (o el puerto que se configuró).
- Token: token mostrado por el instalador del agente.
- Huella SHA-256: huella de 64 caracteres hexadecimales mostrada por el agente, sin dos puntos.
- MAC: opcional, necesaria para Wake-on-LAN.
- Broadcast: opcional, por ejemplo 192.168.1.255.

Pulsa Guardar. Después usa Comprobar. Android valida TLS contra la huella exacta, y envía el token dentro de HTTPS.

## 5. Wake-on-LAN
Wake-on-LAN requiere:
- BIOS/UEFI y tarjeta de red compatibles.
- Activar Wake-on-LAN en firmware/driver.
- MAC correcta del adaptador que recibe el paquete.
- PC conectado a alimentación; en portátiles, el firmware puede desactivar WOL al apagar o cerrar tapa.
- En Wi-Fi puede no funcionar; normalmente requiere Ethernet.
- Broadcast correcto para la subred.
El botón Encender envía el paquete mágico UDP a puerto 9. No garantiza encendido si el hardware no lo admite.

## Seguridad
- No se exponen puertos en router ni se recomienda port-forwarding.
- El agente rechaza clientes que no tengan IP privada o loopback.
- Cada agente tiene token aleatorio y certificado propio.
- Android exige huella SHA-256 exacta antes de enviar token.
- Solo se aceptan acciones predefinidas; no hay endpoint para ejecutar comandos arbitrarios.
- El servicio Linux se ejecuta como usuario y usa sudoers limitado.
- Cambiar/reinstalar certificado requiere actualizar la huella en la app.
- HTTP sin cifrar está deshabilitado en Android.
- Mantener PC y teléfono en Wi-Fi de confianza; un token filtrado debe rotarse eliminando `config.json` y `cert.pem`/`key.pem`, luego reiniciando agente y actualizando la app.

## Nota
Este es un MVP de desarrollo, no un producto auditado. Antes de usarlo en equipos críticos, revisar firewall, redes, permisos y comportamiento de suspensión/encendido en cada modelo.

## Bloquear sesión
- Linux: busca una sesión gráfica activa del mismo usuario y solicita el bloqueo mediante `loginctl lock-session`.
- Windows: solicita el bloqueo con `rundll32.exe user32.dll,LockWorkStation`.
- El bloqueo no apaga ni suspende el equipo.

## PC de escritorio Ethernet
Instala el agente correspondiente en cada PC. Conecta el PC y el teléfono a la misma LAN. En Android registra IP privada, puerto, token y huella SHA-256 propios de ese agente. Para Wake-on-LAN, registra la MAC Ethernet y el broadcast correcto (por ejemplo `192.168.1.255` para `192.168.1.0/24`) y reserva la IP en el router. En Linux, `ethtool INTERFAZ` debe mostrar soporte `g` y `Wake-on: g`. En Windows, habilita Magic Packet en las propiedades avanzadas del adaptador. El encendido desde apagado total depende de BIOS/UEFI, NIC y alimentación; no se garantiza en todos los equipos.
