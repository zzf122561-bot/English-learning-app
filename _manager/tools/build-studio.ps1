[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$SourceWorktree,
    [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9_-]{1,24}$')][string]$BuildId,
    [string]$CacheDirectory = '',
    [string]$BuildPython = ''
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$sourceRoot = [IO.Path]::GetFullPath($SourceWorktree)
$module = Join-Path $sourceRoot 'desktop-studio'
$python = if ($BuildPython) { [IO.Path]::GetFullPath($BuildPython) } else { Join-Path $module '.local/build-venv/Scripts/python.exe' }
if (!(Test-Path -LiteralPath $python)) { throw 'Prepare the isolated locked build environment first' }
if (@(& git -C $sourceRoot status --porcelain).Count) { throw 'Studio builds require a clean source checkout' }
$commit = (& git -C $sourceRoot rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0) { throw 'Cannot identify Studio source' }
# Short output roots avoid Windows path failures in deeply nested upstream license metadata.
$output = Join-Path $repo "_manager/local/studio-build/$BuildId"
if (Test-Path -LiteralPath $output) { throw 'Never overwrite a candidate build directory' }
if (!$CacheDirectory) { $CacheDirectory = Join-Path $repo "_manager/local/studio-cache/$BuildId" }
$log = Join-Path $repo "_manager/local/studio-build-$BuildId.log"
if (Test-Path -LiteralPath $log) { throw 'Preserving existing build evidence' }
$spec = Join-Path $module 'SaberStudio.spec'
$lockHash = (Get-FileHash -LiteralPath (Join-Path $module 'requirements.lock') -Algorithm SHA256).Hash.ToLowerInvariant()
& $python -m PyInstaller --distpath $output --workpath $CacheDirectory $spec *> $log
$buildExit = $LASTEXITCODE
Get-Content -LiteralPath $log -Tail 25
if ($buildExit -ne 0) { throw "Studio build failed; evidence retained: $log" }
if (@(& git -C $sourceRoot status --porcelain).Count -or (& git -C $sourceRoot rev-parse HEAD).Trim() -ne $commit) { throw 'Source changed during build' }
$candidate = Join-Path $output 'SaberStudio'
if (!(Test-Path -LiteralPath (Join-Path $candidate 'SaberStudio.exe'))) { throw 'Missing frozen entrypoint' }
[ordered]@{sourceCommit=$commit;sourceWorktree=$sourceRoot;candidate=$candidate;requirementsSha256=$lockHash;clean=$true;completedUtc=[DateTime]::UtcNow.ToString('o');buildLog=$log} |
    ConvertTo-Json | Set-Content -LiteralPath (Join-Path $repo "_manager/local/studio-build-receipt-$BuildId.json") -Encoding utf8NoBOM
Write-Output "FROZEN_CANDIDATE_READY: $candidate"
