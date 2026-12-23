#!/bin/sh
# Downloads Jason's voice (Supertonic 3, English and Korean) and the sherpa-onnx speech engine. Too large to keep in git; run once before building.
set -eu
cd "$(dirname "$0")/app"
SHERPA=1.13.8
RELEASES=https://github.com/k2-fsa/sherpa-onnx/releases/download
mkdir -p libs src/main/assets
curl -fsSL --retry 3 -o libs/sherpa-onnx.aar "$RELEASES/v$SHERPA/sherpa-onnx-static-link-onnxruntime-$SHERPA.aar"
curl -fsSL --retry 3 -o voice.tar.bz2 "$RELEASES/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2"
# Fails here if either file is ever different from the one that was tested.
if grep -q voice.tar.bz2 ../voice.sha256; then sha256sum -c ../voice.sha256; else sha256sum -c ../voice.sha256; sha256sum voice.tar.bz2; fi
rm -rf src/main/assets/voice
mkdir src/main/assets/voice
tar -xjf voice.tar.bz2 -C src/main/assets/voice --strip-components=1
rm voice.tar.bz2
ls src/main/assets/voice
