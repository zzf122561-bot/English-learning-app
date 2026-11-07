param([Parameter(Mandatory)][ValidateSet('kokoro','pocket')][string]$Engine)
$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$localRoot = Join-Path $repoRoot '_manager/local/pc-tts-audition'
$env:UV_CACHE_DIR = Join-Path $localRoot 'uv-cache'
$env:HF_HOME = Join-Path $localRoot 'hf-cache'
$env:HF_HUB_DISABLE_IMPLICIT_TOKEN = '1'
$env:HF_HUB_DISABLE_XET = '1'
$python = Join-Path $localRoot ($Engine + '-env/Scripts/python.exe')
if (!(Test-Path -LiteralPath $python)) { throw 'Create the isolated Python 3.12 environment first.' }
$packages = if ($Engine -eq 'kokoro') {
    @('kokoro==0.9.4', 'transformers>=4.46,<5', 'soundfile', 'espeakng-loader==0.2.4',
      'https://github.com/explosion/spacy-models/releases/download/en_core_web_sm-3.8.0/en_core_web_sm-3.8.0-py3-none-any.whl')
} else { @('pocket-tts==4.0.1', 'soundfile') }
$lock = Join-Path $PSScriptRoot ($Engine + '-requirements.txt')
$requirements = if (Test-Path -LiteralPath $lock) { @('--requirements', $lock) } else { $packages }
$nativeArgs = @('pip', 'install', '--python', $python, '--torch-backend', 'cpu', '--default-index', 'https://pypi.org/simple') + $requirements
& uv @nativeArgs
if ($LASTEXITCODE -ne 0) { throw "$Engine installation failed." }
& uv pip freeze --python $python | Set-Content -LiteralPath (Join-Path $localRoot ($Engine + '-requirements.txt')) -Encoding utf8
if ($LASTEXITCODE -ne 0) { throw 'Failed to record installed dependencies.' }
