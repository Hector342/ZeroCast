#!/usr/bin/env python3
"""ZeroCast UDP receiver scaffold. Wire header is 16 bytes, network byte order."""
import argparse
import socket
import struct
import subprocess
import sys
import time

HEADER = struct.Struct("!4sBBHIHH")
MAGIC = b"ZCST"
VERSION, VIDEO = 1, 1
MAX_FRAME_BYTES = 4 * 1024 * 1024
FRAME_TIMEOUT = 0.35

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--bind", default="0.0.0.0")
    ap.add_argument("--port", type=int, default=5000)
    ap.add_argument("--no-play", action="store_true")
    args = ap.parse_args()

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 4 * 1024 * 1024)
    sock.bind((args.bind, args.port))
    print(f"ZeroCast escuchando en {args.bind}:{args.port}", flush=True)

    player = None
    if not args.no_play:
        player = subprocess.Popen(
            ["ffplay", "-loglevel", "warning", "-fflags", "nobuffer",
             "-flags", "low_delay", "-framedrop", "-f", "h264", "-framerate", "60", "-i", "pipe:0"],
            stdin=subprocess.PIPE)

    frames = {}
    try:
        while True:
            packet, _ = sock.recvfrom(65535)
            if len(packet) <= HEADER.size:
                continue
            magic, version, channel, _flags, frame_id, frag_idx, frag_cnt = HEADER.unpack_from(packet)
            if magic != MAGIC or version != VERSION or channel != VIDEO:
                continue
            payload = packet[HEADER.size:]
            if frag_cnt < 1 or frag_idx >= frag_cnt:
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
                if player and player.poll() is None:
                    try:
                        player.stdin.write(access_unit)
                        player.stdin.flush()
                    except (BrokenPipeError, OSError):
                        print("ffplay terminó; recepción continúa sin reproducción.", file=sys.stderr)
                        player = None
    except KeyboardInterrupt:
        print("\nDeteniendo ZeroCast.")
    finally:
        sock.close()
        if player and player.poll() is None:
            player.terminate()

if __name__ == "__main__":
    main()
