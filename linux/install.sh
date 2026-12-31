#!/usr/bin/env bash
set -euo pipefail
sudo apt update
sudo apt install -y python3 git gh ffmpeg mpv pulseaudio-utils iw
echo "ZeroCast receiver dependencies installed."
