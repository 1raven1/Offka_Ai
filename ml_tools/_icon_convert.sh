#!/bin/bash
# Converts the launcher picture (JPG) into PNG icons for every Android density bucket.
set -e
SRC=/mnt/f/Dewiar/Projects/AI/Ai_files/Offka_Ai.jpg
OUT=/mnt/f/Dewiar/Projects/AI/Offka_Ai/ml_tools/_icon_out
mkdir -p "$OUT"
if ! command -v convert >/dev/null 2>&1; then
    echo "imagemagick missing, installing it in WSL"
    apt-get update -qq >/dev/null
    DEBIAN_FRONTEND=noninteractive apt-get install -y -qq imagemagick >/dev/null
fi
echo "--- source picture:"
identify "$SRC"
convert "$SRC" -resize 1024x1024^ -gravity center -extent 1024x1024 -background white "$OUT/icon_square.png"
for pair in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
    d=${pair%%:*}; s=${pair##*:}
    convert "$OUT/icon_square.png" -resize ${s}x${s} "$OUT/ic_launcher_${d}.png"
done
for pair in mdpi:108 hdpi:162 xhdpi:216 xxhdpi:324 xxxhdpi:432; do
    d=${pair%%:*}; s=${pair##*:}
    convert "$OUT/icon_square.png" -resize ${s}x${s} "$OUT/ic_launcher_fg_${d}.png"
done
echo "--- produced files:"
ls -l "$OUT"
