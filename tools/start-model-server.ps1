<#
Runs the fine-tuned prescription model on this computer for the ParchaPulse app.

-ModelDir must contain:
  llama-bin\llama-server.exe
  out\parchapulse-Q4_K_M.gguf
  out\mmproj-parchapulse-f16.gguf

The server listens on 127.0.0.1 only. Phones connected by USB (with USB debugging on)
reach it through "adb reverse". Keep this window open while scanning; Ctrl+C stops it.
#>
param(
    [string]$ModelDir = $env:PARCHAPULSE_MODEL_DIR,
    [int]$Port = 8177   # Must match LocalPrescriptionScanner.DEFAULT_BASE_URL
)
$ErrorActionPreference = 'Stop'

if (-not $ModelDir) { throw 'Pass -ModelDir, or set PARCHAPULSE_MODEL_DIR to the folder with llama-bin and out.' }
$exe = Join-Path $ModelDir 'llama-bin\llama-server.exe'
$model = Join-Path $ModelDir 'out\parchapulse-Q4_K_M.gguf'
$mmproj = Join-Path $ModelDir 'out\mmproj-parchapulse-f16.gguf'
foreach ($file in $exe, $model, $mmproj) {
    if (-not (Test-Path -LiteralPath $file)) { throw "Missing file: $file" }
}
if (Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue) {
    throw "Port $Port is already in use. The model server may already be running in another window."
}

$adb = $null
foreach ($sdk in $env:ANDROID_HOME, (Join-Path $env:LOCALAPPDATA 'Android\Sdk')) {
    if ($sdk -and -not $adb) {
        $candidate = Join-Path $sdk 'platform-tools\adb.exe'
        if (Test-Path -LiteralPath $candidate) { $adb = $candidate }
    }
}

# Prefer the NVIDIA card; otherwise run on the processor.
$deviceArgs = '--device none'
foreach ($line in (& $exe --list-devices)) {
    if ($line -match '^\s*(\S+):\s+NVIDIA') { $deviceArgs = "--device $($Matches[1]) -ngl 99"; break }
}

function Invoke-WarmUp {
    # The first image is slow while the graphics card prepares, so send a small one now.
    Add-Type -AssemblyName System.Drawing
    $bitmap = New-Object System.Drawing.Bitmap 1200, 1600
    $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
    $font = New-Object System.Drawing.Font 'Arial', 40
    $stream = New-Object System.IO.MemoryStream
    try {
        $graphics.Clear([System.Drawing.Color]::White)
        $graphics.DrawString('Warm-up page', $font, [System.Drawing.Brushes]::Black, 80, 80)
        $bitmap.Save($stream, [System.Drawing.Imaging.ImageFormat]::Jpeg)
        $url = 'data:image/jpeg;base64,' + [Convert]::ToBase64String($stream.ToArray())
    } finally {
        $stream.Dispose(); $font.Dispose(); $graphics.Dispose(); $bitmap.Dispose()
    }
    $body = '{"max_tokens":8,"temperature":0,"chat_template_kwargs":{"enable_thinking":false},' +
        '"messages":[{"role":"user","content":[{"type":"image_url","image_url":{"url":"' + $url + '"}},' +
        '{"type":"text","text":"Read this."}]}]}'
    Invoke-RestMethod -Uri "http://127.0.0.1:$Port/v1/chat/completions" -Method Post `
        -ContentType 'application/json' -Body $body -TimeoutSec 180 | Out-Null
}

$log = Join-Path $ModelDir 'out\app-server.log'
$arguments = "-m `"$model`" --mmproj `"$mmproj`" $deviceArgs -c 8192 -np 1 --host 127.0.0.1 --port $Port"
Write-Host "Starting model ($deviceArgs)..."
$server = Start-Process -FilePath $exe -ArgumentList $arguments -NoNewWindow -PassThru `
    -RedirectStandardError $log -RedirectStandardOutput "$log.out"
try {
    $deadline = (Get-Date).AddMinutes(3)
    while ($true) {
        if ($server.HasExited) { throw "The model server stopped. See $log" }
        try { Invoke-RestMethod "http://127.0.0.1:$Port/health" -TimeoutSec 2 | Out-Null; break } catch { }
        if ((Get-Date) -gt $deadline) { throw "The model was not ready after 3 minutes. See $log" }
        Start-Sleep -Milliseconds 500
    }
    Write-Host 'Warming up...'
    Invoke-WarmUp
    Write-Host "READY on 127.0.0.1:$Port. Keep this window open. Press Ctrl+C to stop."
    if (-not $adb) { Write-Warning 'adb was not found, so phones cannot be connected. Install Android SDK Platform-Tools.' }

    # A USB drop removes the phone's route to this port, so keep checking and restore it quickly.
    # The route is only added when missing; the app waits a few seconds for it to come back.
    $known = @()
    while (-not $server.HasExited) {
        if ($adb) {
            $phones = @(& $adb devices | Where-Object { $_ -match "^(\S+)\s+device$" } | ForEach-Object { ($_ -split '\s+')[0] })
            foreach ($phone in $phones) {
                if ((& $adb -s $phone reverse --list) -match "tcp:$Port tcp:$Port") { continue }
                & $adb -s $phone reverse "tcp:$Port" "tcp:$Port" | Out-Null
                if ($LASTEXITCODE -eq 0) { Write-Host "$(Get-Date -Format HH:mm:ss) Phone connected: $phone" }
            }
            foreach ($phone in $known) {
                if ($phones -notcontains $phone) { Write-Host "$(Get-Date -Format HH:mm:ss) Phone disconnected: $phone. Check the USB cable." }
            }
            $known = $phones
        }
        Start-Sleep -Seconds 1
    }
    throw "The model server stopped. See $log"
} finally {
    if (-not $server.HasExited) { Stop-Process -Id $server.Id -Force }
}
