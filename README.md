# ZeroCast 0.1

Proyecto experimental de transmisión local Android → Linux.

## Estado
- Captura de pantalla, codificación H.264 y envío UDP: implementados (sin probar en un teléfono).
- Receptor Linux con ffplay: incluido.
- Audio del teléfono (PCM 48 kHz): implementado. Algunas apps no permiten capturarlo.
- Wi-Fi Direct y bitrate adaptativo: pendientes.

## Uso
1. Inicia el receptor en Linux.
2. En la app, escribe la IP del equipo Linux y toca "Iniciar transmisión".

## Debian 13
```bash
sudo apt update
sudo apt install python3 ffmpeg pulseaudio-utils mpv
cd linux
python3 zerocast_receiver.py --bind 0.0.0.0 --port 5000
```

Conecta Debian al hotspot del POCO y utiliza la IP de Debian como destino desde Android.

## Diseño
H.264 por MediaCodec, UDP con fragmentación, buffers acotados, descarte de cuadros viejos,
control adaptativo de bitrate/resolución y audio en canal separado. Ningún protocolo elimina
las limitaciones físicas del enlace inalámbrico.
