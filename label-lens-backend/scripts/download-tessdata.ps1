# Downloads the Tesseract English model used by the backend OCR (about 15 MB) into ./tessdata
$ErrorActionPreference = "Stop"
$target = Join-Path $PSScriptRoot "..\tessdata"
New-Item -ItemType Directory -Force -Path $target | Out-Null
$file = Join-Path $target "eng.traineddata"
if (Test-Path $file) { Write-Host "Already present: $file"; exit 0 }
Invoke-WebRequest -Uri "https://github.com/tesseract-ocr/tessdata_best/raw/main/eng.traineddata" -OutFile $file
Write-Host "Saved $file"
