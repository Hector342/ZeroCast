# ZeroCast

Transmite la pantalla y el audio de un teléfono Android a una PC con Linux por la red local.

## Requisitos
- Teléfono con Android 10 o posterior.
- PC con Debian 13 u otra distribución equivalente.
- Ambos en la misma red: anclaje USB (recomendado) o hotspot del teléfono.

## Dependencias en Debian
```bash
sudo apt update
sudo apt install git gh python3 ffmpeg mpv pulseaudio-utils iw
```

| Paquete | Para qué |
|---|---|
| `python3` | Ejecuta el receptor |
| `mpv` | Reproduce el video (opción preferida) |
| `ffmpeg` | Incluye `ffplay`, reproductor alterno |
| `pulseaudio-utils` | Incluye `pacat`, para el audio |
| `git`, `gh` | Descargar y actualizar el repositorio |
| `iw` | Apagar el ahorro de energía del Wi-Fi |

## Descargar el proyecto
El repositorio es privado, así que primero inicia sesión en GitHub:
```bash
gh auth login      # GitHub.com, HTTPS, navegador
gh auth setup-git
git clone https://github.com/Hector342/ZeroCast.git
cd ZeroCast
```
Para actualizar después: `git pull`.

## Instalar la app
1. En GitHub abre **Actions**, entra a la compilación más reciente y descarga `ZeroCast-debug`.
2. Desinstala la versión anterior (la firma cambia en cada compilación).
3. Descomprime, abre el APK y permite instalar desde esa fuente.

## Uso
1. Conecta el teléfono y la PC (USB o hotspot).
2. En la PC: `python3 linux/zerocast_receiver.py`
3. En otra terminal obtén la IP de la PC: `hostname -I`
4. En la app escribe esa IP y toca **Iniciar transmisión**.
5. Acepta el permiso de captura y el de micrófono (Android lo exige para el audio interno).

Para terminar: **Detener** en la app y `Ctrl+C` en la PC.

### Opciones del receptor
| Opción | Efecto |
|---|---|
| `--window` | Abre en ventana en vez de pantalla completa |
| `--fill` | Llena la pantalla recortando bordes, sin deformar (solo mpv) |
| `--stretch` | Estira la imagen a toda la pantalla; la deforma (solo mpv) |
| `--screen HDMI-1` | Abre el video en esa salida; los nombres salen con `xrandr` (solo mpv) |
| `--ffplay` | Usa `ffplay` aunque `mpv` esté instalado |
| `--no-audio` | Solo video |
| `--port N` | Otro puerto (la app usa 5000) |

En la ventana de video, `f` alterna pantalla completa, `w` acerca la imagen, `W` la aleja y `q` la cierra.

### Calidad y volumen
| Calidad | Ajustes |
|---|---|
| Baja | 854 px, 30 fps, 3 Mbps |
| **Normal** (predeterminada) | 1280 px, 60 fps, 8 Mbps |
| Alta | 1920 px, 60 fps, 14 Mbps |
| Fluida | 1280 px, 120 fps, 12 Mbps |
| Ultra | 2560 px, 60 fps, 24 Mbps |

El control de volumen (0 a 100 %) ajusta el audio que se envía. El volumen de la PC marca el máximo. Con **Controlar con los botones del teléfono** activado, el volumen multimedia del teléfono también lo sube y baja durante la transmisión.

## Mejorar el enlace y reducir el retraso
1. **Usa anclaje USB.** Actívalo en los ajustes de red del teléfono y escribe en la app la nueva IP de la PC. Es la opción más estable.
2. **Con Wi-Fi, apaga el ahorro de energía** (cambia `wlan0` por el nombre que muestre `sudo /usr/sbin/iw dev`):
   ```bash
   sudo /usr/sbin/iw dev wlan0 set power_save off
   ```
3. **Amplía el búfer de red** (se restablece al reiniciar):
   ```bash
   sudo sysctl -w net.core.rmem_max=2097152
   ```
4. Deja la calidad en **Normal**; si se traba, prueba **Baja**.
5. Cierra programas pesados en la PC y evita otras descargas en la red.

No es posible un retraso de cero.

## Solución de problemas
| Problema | Qué revisar |
|---|---|
| No aparece video | La IP, que ambos estén en la misma red y el firewall (`sudo ufw allow 5000/udp` si usas ufw) |
| No sale "Audio: llegan datos" | Última versión de la app y permiso de micrófono |
| Llegan datos pero sin sonido | La app de origen no permite capturar audio, o el volumen está en 0 |
| "Sin audio: instala…" | Instala `pulseaudio-utils` |
| Se traba | Calidad Baja, anclaje USB o `--ffplay` para comparar |

## Compilar
GitHub Actions genera el APK en cada `push` (`.github/workflows/build.yml`).

## Notas
- La transmisión no va cifrada y el receptor acepta datos de cualquier equipo de la red: úsalo solo en redes de confianza.
- Pendiente: Wi-Fi Direct y bitrate adaptativo.
- Protocolo: [protocol/PROTOCOL.md](protocol/PROTOCOL.md).
