#!/usr/bin/env bash
set -euo pipefail
sudo apt update
sudo apt install -y python3 ffmpeg pulseaudio-utils
echo "ZeroCast receiver dependencies installed."
