param([string]$BuildId = '')
$ErrorActionPreference = 'Stop'
$moduleRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if (-not $BuildId) { $BuildId = Get-Date -Format 'yyyyMMdd-HHmmss' }
if ($BuildId -notmatch '^[A-Za-z0-9_-]+$') { throw 'Invalid build ID' }
$pythonExe = Join-Path $moduleRoot '.local/build-venv/Scripts/python.exe'
if (-not (Test-Path -LiteralPath $pythonExe)) { throw 'Run tools/setup-build.ps1 first' }
$dist = Join-Path $moduleRoot ".local/build-output/$BuildId"
if (Test-Path -LiteralPath $dist) { throw 'Preserving existing output; choose another BuildId' }
$work = Join-Path $moduleRoot ".local/build-cache/$BuildId"
$spec = Join-Path $moduleRoot 'SaberStudio.spec'
& $pythonExe -m PyInstaller --distpath $dist --workpath $work $spec
if ($LASTEXITCODE -ne 0) { throw 'PyInstaller failed' }
Write-Output "Candidate directory: $dist/SaberStudio"
