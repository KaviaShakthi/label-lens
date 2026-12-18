#!/usr/bin/env sh
# Downloads the Tesseract English model used by the backend OCR (about 15 MB) into ./tessdata
set -e
cd "$(dirname "$0")/.."
mkdir -p tessdata
[ -f tessdata/eng.traineddata ] || curl -fL -o tessdata/eng.traineddata https://github.com/tesseract-ocr/tessdata_best/raw/main/eng.traineddata
echo "tessdata ready"
