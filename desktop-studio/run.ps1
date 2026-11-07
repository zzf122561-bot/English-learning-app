param([string]$DataDirectory = '')
$ErrorActionPreference = 'Stop'
$pythonExe = Join-Path $PSScriptRoot '.local/venv/Scripts/python.exe'
$nativeArgs = @((Join-Path $PSScriptRoot 'run_studio.py'))
if ($DataDirectory) { $nativeArgs += @('--data-dir', $DataDirectory) }
& $pythonExe @nativeArgs
exit $LASTEXITCODE
