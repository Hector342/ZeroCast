#!/usr/bin/env python3
"""ZeroCast UDP receiver. Wire header is 16 bytes, network byte order."""
import argparse
import collections
import fcntl
import shutil
import socket
import struct
import subprocess
import sys
import threading
import time

HEADER = struct.Struct("!4sBBHIHH")
MAGIC = b"ZCST"
VERSION, VIDEO, AUDIO = 1, 1, 2
MAX_FRAME_BYTES = 4 * 1024 * 1024
FRAME_TIMEOUT = 0.2
# Access unit delimiter: tells the H.264 parser the frame ended, without waiting for the next one.
AUD = b"\x00\x00\x00\x01\x09\xf0"


def is_key_frame(data):
    """True if the access unit starts with an SPS (the app sends it with every key frame)."""
    start = data.find(b"\x00\x00\x01")
    return 0 <= start < 3 and len(data) > start + 3 and data[start + 3] & 0x1F == 7


class Output:
    """Feeds a player from its own thread and drops data instead of accumulating delay."""

    def __init__(self, name, command, limit, needs_key=False, pipe_size=None):
        self.name, self.limit, self.needs_key = name, limit, needs_key
        self.waiting_key = needs_key
        self.queue = collections.deque()
        self.ready = threading.Condition()
        self.process = subprocess.Popen(command, stdin=subprocess.PIPE, bufsize=0)
        if pipe_size:
            try:
                fcntl.fcntl(self.process.stdin, getattr(fcntl, "F_SETPIPE_SZ", 1031), pipe_size)
            except OSError:
                pass
        threading.Thread(target=self._run, daemon=True).start()

    def push(self, data):
        with self.ready:
            if len(self.queue) >= self.limit:
                if self.needs_key:
                    # H.264 cannot skip single frames: discard and resume at a key frame.
                    self.queue.clear()
                    self.waiting_key = True
                else:
                    self.queue.popleft()
            if self.waiting_key:
                if not is_key_frame(data):
                    return
                self.waiting_key = False
            self.queue.append(data)
            self.ready.notify()

    def _run(self):
        while True:
            with self.ready:
                while not self.queue:
                    self.ready.wait()
                data = memoryview(self.queue.popleft())
            try:
                while data:
                    data = data[self.process.stdin.write(data):]
            except (BrokenPipeError, OSError):
                print(f"El reproductor de {self.name} terminó.", file=sys.stderr)
                return

    def close(self):
        if self.process.poll() is None:
            self.process.terminate()


def video_command(fullscreen, use_ffplay, fill=False, stretch=False, screen=None):
    if not use_ffplay and shutil.which("mpv"):
        picture = []
        if fill:
            picture.append("--panscan=1.0")  # enlarge and crop, without deforming
        if stretch:
            picture.append("--keepaspect=no")
        if screen:
            picture += [f"--screen-name={screen}", f"--fs-screen-name={screen}"]
        return ["mpv", *(["--fs"] if fullscreen else []), *picture, "--profile=low-latency", "--untimed",
                "--no-cache", "--no-audio",
                # Raw H.264 carries no frame rate: without this mpv assumes 25 fps.
                "--container-fps-override=60",
                # Show each frame as soon as it is decoded, with no queue in the GPU driver.
                "--video-sync=desync", "--swapchain-depth=1", "--opengl-swapinterval=0", "--hwdec=auto-safe", "--vd-lavc-threads=1",
                "--demuxer=lavf", "--demuxer-lavf-format=h264", "--demuxer-lavf-probesize=32",
                "--demuxer-lavf-analyzeduration=0", "--msg-level=all=warn", "-"]
    if fill or stretch or screen:
        print("--fill, --stretch y --screen solo funcionan con mpv.", file=sys.stderr)
    return ["ffplay", *(["-fs"] if fullscreen else []), "-loglevel", "warning", "-fflags", "nobuffer", "-flags", "low_delay",
            "-probesize", "32", "-analyzeduration", "0", "-sync", "ext", "-noframedrop",
            "-f", "h264", "-i", "pipe:0", "-vf", "setpts=0"]


def audio_command():
    if shutil.which("pacat"):
        return ["pacat", "--playback", "--raw", "--format=s16le", "--rate=48000",
                "--channels=2", "--latency-msec=30"]
    if shutil.which("aplay"):
        return ["aplay", "-q", "-t", "raw", "-f", "S16_LE", "-r", "48000", "-c", "2",
                "--buffer-time=60000"]
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--bind", default="0.0.0.0")
    ap.add_argument("--port", type=int, default=5000)
    ap.add_argument("--no-play", action="store_true")
    ap.add_argument("--no-audio", action="store_true")
    ap.add_argument("--ffplay", action="store_true", help="usar ffplay aunque mpv esté instalado")
    ap.add_argument("--window", action="store_true", help="no abrir en pantalla completa")
    ap.add_argument("--fill", action="store_true", help="llenar la pantalla recortando bordes")
    ap.add_argument("--stretch", action="store_true", help="estirar a toda la pantalla (deforma)")
    ap.add_argument("--screen", metavar="NOMBRE", help="salida donde abrir el video, p. ej. HDMI-1")
    args = ap.parse_args()

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    # A large socket buffer would hold seconds of old video when the computer falls behind.
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 1024 * 1024)
    sock.bind((args.bind, args.port))
    print(f"ZeroCast escuchando en {args.bind}:{args.port}", flush=True)

    video = audio = None
    if not args.no_play:
        video = Output("video", video_command(not args.window, args.ffplay,
                                               args.fill, args.stretch, args.screen), limit=12, needs_key=True)
        if not args.no_audio:
            command = audio_command()
            if command:
                audio = Output("audio", command, limit=12, pipe_size=4096)
            else:
                print("Sin audio: instala pulseaudio-utils o alsa-utils.", file=sys.stderr)

    if video:
        print(f"Video: se reproducirá con {video.process.args[0]}", flush=True)
    if audio:
        print(f"Audio: se reproducirá con {audio.process.args[0]}", flush=True)
    heard_packet = heard_sound = False
    frames = {}
    shown, since = 0, time.monotonic()
    try:
        while True:
            packet, _ = sock.recvfrom(65535)
            if len(packet) <= HEADER.size:
                continue
            magic, version, channel, flags, frame_id, frag_idx, frag_cnt = HEADER.unpack_from(packet)
            if magic != MAGIC or version != VERSION:
                continue
            payload = packet[HEADER.size:]
            if channel == AUDIO:
                if flags == 1:
                    if not heard_packet:
                        heard_packet = True
                        print("Audio: llegan datos del teléfono.", flush=True)
                    if not heard_sound and any(payload):
                        heard_sound = True
                        print("Audio: los datos ya traen sonido.", flush=True)
                    if audio:
                        audio.push(payload)
                continue
            if channel != VIDEO or frag_cnt < 1 or frag_idx >= frag_cnt:
                continue
            now = time.monotonic()
            for key, value in list(frames.items()):
                if now - value["time"] > FRAME_TIMEOUT:
                    del frames[key]
            item = frames.setdefault(frame_id, {"time": now, "count": frag_cnt, "parts": {}, "size": 0})
            if item["count"] != frag_cnt or frag_idx in item["parts"]:
                continue
            item["parts"][frag_idx] = payload
            item["size"] += len(payload)
            if item["size"] > MAX_FRAME_BYTES:
                del frames[frame_id]
                continue
            if len(item["parts"]) == item["count"]:
                access_unit = b"".join(item["parts"][i] for i in range(item["count"]))
                del frames[frame_id]
                if video:
                    video.push(access_unit + AUD)
                shown += 1
                if now - since >= 5:
                    print(f"Video: {shown / (now - since):.0f} fps recibidos.", flush=True)
                    shown, since = 0, now
    except KeyboardInterrupt:
        print("\nDeteniendo ZeroCast.")
    finally:
        sock.close()
        for output in (video, audio):
            if output:
                output.close()


if __name__ == "__main__":
    main()
