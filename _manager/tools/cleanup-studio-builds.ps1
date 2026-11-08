[CmdletBinding()]
param([switch]$Execute)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$recordPath = Join-Path $repo '_manager/local/studio-build-cleanup.json'
$artifact = Get-Content -LiteralPath (Join-Path $repo '_manager/releases/studio/v0.1.0/test.001/ARTIFACT.json') -Raw | ConvertFrom-Json
$longRun = Get-Content -LiteralPath (Join-Path $repo 'desktop-studio/.local/manager-long-v0_1_0-test001/RESULT.json') -Raw | ConvertFrom-Json
if ($longRun.status -ne 'PASS' -or !$longRun.preservedCompletedAudio -or $longRun.completed -ne 118) { throw 'Replace and verify the full program before cleanup' }
$exeHash = (Get-FileHash -LiteralPath $artifact.entrypoint -Algorithm SHA256).Hash.ToLowerInvariant()
if ($exeHash -ne $artifact.exeSha256 -or $exeHash -ne $longRun.executableSha256) { throw 'Verified replacement identity mismatch' }
$roots = @(
    (Join-Path $repo '_manager/local'),
    'C:\Users\zzf86\.codex\worktrees\6bc7\Codex_EnglishApp\desktop-studio\.local'
) | ForEach-Object { [IO.Path]::GetFullPath($_).TrimEnd([IO.Path]::DirectorySeparatorChar) }
# Exact retired build copies/caches only. Preserve source, environments, logs, fixtures,
# user data, the new archive, and the legacy Qwen worktree pending user acceptance.
$targets = @(
    (Join-Path $repo '_manager/local/studio-build/24eb07e-t1'),
    (Join-Path $repo '_manager/local/studio-build/b525b00-t1'),
    (Join-Path $repo '_manager/local/studio-build/f9c4ef0-t1'),
    (Join-Path $repo '_manager/local/studio-build/c7dee0b-t1'),
    (Join-Path $repo '_manager/local/studio-cache/b525b00-t1'),
    (Join-Path $repo '_manager/local/studio-cache/f9c4ef0-t1'),
    (Join-Path $repo '_manager/local/studio-cache/c7dee0b-t1'),
    (Join-Path $repo '_manager/local/studio-diagnostics/torchsrc'),
    'C:\Users\zzf86\.codex\worktrees\6bc7\Codex_EnglishApp\desktop-studio\.local\build-output\v0_1_0-test001-24eb07e',
    'C:\Users\zzf86\.codex\worktrees\6bc7\Codex_EnglishApp\desktop-studio\.local\build-cache\v0_1_0-test001-24eb07e'
)
$rows = @()
foreach ($target in $targets) {
    $absolute = [IO.Path]::GetFullPath($target)
    if (!@($roots | Where-Object { $absolute.StartsWith($_ + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase) }).Count) { throw "Target escaped authorized roots: $absolute" }
    if (!(Test-Path -LiteralPath $absolute)) { continue }
    $resolved = (Resolve-Path -LiteralPath $absolute).Path
    if (![string]::Equals($absolute, $resolved, [StringComparison]::OrdinalIgnoreCase)) { throw "Resolved target changed: $absolute" }
    $item = Get-Item -LiteralPath $resolved -Force
    if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Linked cleanup root: $resolved" }
    $children = @(Get-ChildItem -LiteralPath $resolved -Recurse -Force)
    if (@($children | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }).Count) { throw "Linked cleanup descendant: $resolved" }
    $files = @($children | Where-Object { !$_.PSIsContainer })
    $rows += [ordered]@{path=$resolved; files=$files.Count; bytes=[long](($files | Measure-Object Length -Sum).Sum); deleted=$false}
}
$record = [ordered]@{replacement=$artifact.entrypoint; sourceCommit=$artifact.sourceCommit; longRunPassed=$true; execute=[bool]$Execute; createdUtc=[DateTime]::UtcNow.ToString('o'); targets=$rows}
if ($Execute) {
    if (Test-Path -LiteralPath $recordPath) { throw 'Preserving the earlier cleanup receipt; inspect it before another execution' }
    $record | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $recordPath -Encoding utf8NoBOM
    foreach ($row in $rows) {
        Remove-Item -LiteralPath $row.path -Recurse -Force
        if (Test-Path -LiteralPath $row.path) { throw "Cleanup incomplete: $($row.path)" }
        $row.deleted = $true
        $record | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $recordPath -Encoding utf8NoBOM
    }
}
$totalFiles = 0L
$totalBytes = 0L
foreach ($row in $rows) { $totalFiles += [long]$row.files; $totalBytes += [long]$row.bytes }
[ordered]@{execute=[bool]$Execute; targets=$rows.Count; files=$totalFiles; bytes=$totalBytes} | ConvertTo-Json
