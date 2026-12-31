# ZeroCast 0.1

Proyecto experimental de transmisión local Android → Linux.

## Estado honesto del starter
- Estructura Android/Kotlin y pantalla inicial: incluida.
- Permiso MediaProjection y servicio foreground: scaffold incluido.
- Emisor MediaCodec/UDP: pendiente.
- Receptor UDP H.264: scaffold funcional para datagramas del protocolo.
- Audio Opus y sincronización: pendiente.
- Hotspot: primer transporte previsto.
- Wi-Fi Direct: backend previsto, negociación P2P aún pendiente.

No es todavía un Chromecast funcional ni una aplicación lista para instalar.

## Debian 13
```bash
sudo apt update
sudo apt install python3 ffmpeg
cd linux
python3 zerocast_receiver.py --bind 0.0.0.0 --port 5000
```

Conecta Debian al hotspot del POCO y utiliza la IP de Debian como destino desde Android.

## Diseño
H.264 por MediaCodec, UDP con fragmentación, buffers acotados, descarte de cuadros viejos,
control adaptativo de bitrate/resolución y audio en canal separado. Ningún protocolo elimina
las limitaciones físicas del enlace inalámbrico.
