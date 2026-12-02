$ErrorActionPreference = 'Stop'
$vendor = Join-Path $PSScriptRoot 'vendor'
$artifact = Join-Path $vendor 'sherpa-onnx-2.0.3.aar'
$expected = '4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50'

if ((Test-Path -LiteralPath $artifact) -and (Get-FileHash -LiteralPath $artifact).Hash -eq $expected) {
    Write-Output $artifact
    return
}

New-Item -ItemType Directory -Path $vendor -Force | Out-Null
$download = "$artifact.download"
$url = 'https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar'
curl.exe --fail --location --silent --show-error --max-time 180 --output $download $url
if ($LASTEXITCODE -ne 0) { throw "Sherpa download failed ($LASTEXITCODE)." }
if ((Get-FileHash -LiteralPath $download).Hash -ne $expected) { throw 'Sherpa runtime checksum mismatch.' }
Move-Item -LiteralPath $download -Destination $artifact -Force
Write-Output $artifact
