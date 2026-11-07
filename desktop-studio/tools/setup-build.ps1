param([string]$Python = '3.12')
$ErrorActionPreference = 'Stop'
$moduleRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$uv = (Get-Command uv.exe -ErrorAction Stop).Source
$env:UV_CACHE_DIR = Join-Path $moduleRoot '.local/uv-cache'
$environment = Join-Path $moduleRoot '.local/build-venv'
& $uv venv --python $Python $environment
if ($LASTEXITCODE -ne 0) { throw 'Failed to create isolated build environment' }
$pythonExe = Join-Path $environment 'Scripts/python.exe'
$lock = Join-Path $moduleRoot 'requirements.lock'
& $uv pip sync --python $pythonExe --torch-backend cpu $lock
if ($LASTEXITCODE -ne 0) { throw 'Failed to install locked dependencies' }
Write-Output "Build environment ready: $pythonExe"
