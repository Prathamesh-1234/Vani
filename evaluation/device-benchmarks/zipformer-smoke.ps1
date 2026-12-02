param(
    [string] $WavePath,
    [switch] $CalculatorPrompt
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$vendor = Join-Path $root 'android/vendor/windows-asr'
$runtimeName = 'sherpa-onnx-v2.0.3-win-x64-shared-MD-MinSizeRel-no-tts'
$modelName = 'sherpa-onnx-streaming-zipformer-en-2023-06-26'

function Get-VerifiedArchive($name, $url, $expected) {
    $path = Join-Path $vendor $name
    if (!(Test-Path -LiteralPath $path)) {
        $download = "$path.download"
        curl.exe --fail --location --silent --show-error --max-time 180 --output $download $url
        if ($LASTEXITCODE -ne 0) { throw "Could not download $name." }
        if ((Get-FileHash -LiteralPath $download).Hash -ne $expected) { throw "Checksum mismatch for $name." }
        Move-Item -LiteralPath $download -Destination $path
    }
    if ((Get-FileHash -LiteralPath $path).Hash -ne $expected) { throw "Checksum mismatch for $name." }
    return $path
}

New-Item -ItemType Directory -Path $vendor -Force | Out-Null
$release = 'https://github.com/k2-fsa/sherpa-onnx/releases/download'
$runtimeArchive = Get-VerifiedArchive 'runtime.tar.bz2' "$release/v2.0.3/$runtimeName.tar.bz2" '090745b7aa577af32004e177079a91d49d477615811e832a20f8e7cac5e6a90c'
$modelArchive = Get-VerifiedArchive 'model.tar.bz2' "$release/asr-models/$modelName.tar.bz2" '639e25b578e9e997131402199419c13a941f8e4e198e2da1ce57dbf5cf401282'
$exe = Join-Path $vendor "$runtimeName/bin/sherpa-onnx.exe"
$model = Join-Path $vendor $modelName
$encoder = Join-Path $model 'encoder-epoch-99-avg-1-chunk-16-left-128.int8.onnx'
$decoder = Join-Path $model 'decoder-epoch-99-avg-1-chunk-16-left-128.onnx'
$joiner = Join-Path $model 'joiner-epoch-99-avg-1-chunk-16-left-128.int8.onnx'
$tokens = Join-Path $model 'tokens.txt'
$sample = Join-Path $model 'test_wavs/0.wav'

function Expand-VerifiedArchive($archive) {
    py -c "import sys, tarfile; f=tarfile.open(sys.argv[1]); f.extractall(sys.argv[2], filter='data'); f.close()" $archive $vendor
    if ($LASTEXITCODE -ne 0) { throw "Could not extract $archive." }
}

if (!(Test-Path -LiteralPath $exe)) { Expand-VerifiedArchive $runtimeArchive }
if (@($encoder, $decoder, $joiner, $tokens, $sample | Where-Object { !(Test-Path -LiteralPath $_) }).Count -gt 0) {
    Expand-VerifiedArchive $modelArchive
}

if ($CalculatorPrompt -and $WavePath) { throw 'Choose either CalculatorPrompt or WavePath.' }
$wav = if ($WavePath) { (Resolve-Path -LiteralPath $WavePath).Path } else { $sample }
if ($CalculatorPrompt) {
    Add-Type -AssemblyName System.Speech
    $wav = Join-Path $vendor 'calculation.wav'
    $format = [System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(
        16000, [System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,
        [System.Speech.AudioFormat.AudioChannel]::Mono
    )
    $voice = [System.Speech.Synthesis.SpeechSynthesizer]::new()
    try {
        $voice.SetOutputToWaveFile($wav, $format)
        $voice.Speak('What is eighteen percent of seven hundred and forty?')
    } finally {
        $voice.Dispose()
    }
}
$output = & $exe "--tokens=$tokens" "--encoder=$encoder" "--decoder=$decoder" "--joiner=$joiner" '--num-threads=2' '--model-type=zipformer2' $wav 2>&1
if ($LASTEXITCODE -ne 0) { throw ($output -join [Environment]::NewLine) }

$json = $output | ForEach-Object { $_.ToString() } | Where-Object { $_ -match '^\s*\{\s*"text"' } | Select-Object -Last 1
if (!$json) { throw 'The recognizer did not report a transcript.' }
$result = $json | ConvertFrom-Json
if ([string]::IsNullOrWhiteSpace($result.text)) { throw 'The recognizer returned an empty transcript.' }
if (!$WavePath -and !$CalculatorPrompt -and $result.text -notmatch '^AFTER EARLY NIGHTFALL\b') { throw "Unexpected sample transcript: $($result.text)" }

if ($CalculatorPrompt -and $result.text -notmatch 'EIGHTEEN PER\s*CENT OF SEVEN HUNDRED (AND )?FORTY') {
    throw "Unexpected calculator transcript: $($result.text)"
}

$output | ForEach-Object { $_.ToString() } | Where-Object { $_ -match 'Recognizer created in|Real time factor' }
Write-Output $result.text
