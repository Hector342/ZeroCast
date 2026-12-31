#!/usr/bin/env bash
set -euo pipefail
sudo apt update
sudo apt install -y python3 ffmpeg
echo "ZeroCast receiver dependencies installed."
