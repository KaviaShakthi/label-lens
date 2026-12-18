<#
  Label Lens - start everything locally. Run it with start-dev.cmd (double-click) or:
      powershell -ExecutionPolicy Bypass -File .\start-dev.ps1

  Opens two windows ("Label Lens backend" on port 8080 and "Label Lens frontend" on port 5173),
  waits until the backend answers, then opens http://localhost:5173 in your browser.
  To stop Label Lens, close both windows (or press Ctrl+C in each).
#>
$ErrorActionPreference = "Stop"
$backend = Join-Path $PSScriptRoot "label-lens-backend"
$frontend = Join-Path $PSScriptRoot "label_lens\label-lens-react"
$appUrl = "http://localhost:5173"

function Get-Health {
    try {
        return Invoke-RestMethod -Uri "http://localhost:8080/api/health" -TimeoutSec 3
    } catch {
        return $null
    }
}

if (-not (Test-Path -LiteralPath (Join-Path $backend ".env"))) {
    throw "label-lens-backend\.env is missing. Run setup-local.cmd first."
}

$health = Get-Health
if ($health) {
    Write-Host "The backend is already running."
} else {
    Write-Host "Starting the backend window..."
    Start-Process powershell -WorkingDirectory $backend -ArgumentList @(
        "-NoExit", "-Command", "`$Host.UI.RawUI.WindowTitle = 'Label Lens backend'; .\mvnw.cmd spring-boot:run"
    )
}

$frontendUp = $false
try {
    $frontendUp = (Invoke-WebRequest -Uri $appUrl -UseBasicParsing -TimeoutSec 3).StatusCode -eq 200
} catch {
    $frontendUp = $false
}
if (-not $frontendUp) {
    if (-not (Test-Path -LiteralPath (Join-Path $frontend "node_modules"))) {
        Write-Host "Installing frontend packages (first run only)..."
        Push-Location $frontend
        try {
            & npm.cmd install
        } finally {
            Pop-Location
        }
    }
    Write-Host "Starting the frontend window..."
    Start-Process powershell -WorkingDirectory $frontend -ArgumentList @(
        "-NoExit", "-Command", "`$Host.UI.RawUI.WindowTitle = 'Label Lens frontend'; npm.cmd run dev"
    )
}

Write-Host "Waiting for the backend (the first start takes 1-2 minutes)..."
$deadline = (Get-Date).AddMinutes(5)
while (-not $health -and (Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 3
    $health = Get-Health
}
if (-not $health) {
    Write-Warning "The backend has not answered after 5 minutes. Look at the 'Label Lens backend' window for the error."
    exit 1
}

Write-Host ""
Write-Host ("Backend ready.  AI analysis: {0}   Image reading fallback: {1}   OCR: {2}" -f `
    $(if ($health.ai.available) { "on" } else { "OFF (set GROQ_API_KEY in .env)" }),
    $(if ($health.ai.visionAvailable) { "on" } else { "off" }),
    $(if ($health.ocr.available) { "on" } else { "OFF" })) -ForegroundColor Green
Write-Host "Opening $appUrl ..."
Start-Process $appUrl
