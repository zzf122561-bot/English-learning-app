# Reclaim only manager build outputs proven replaceable by their own archive.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^[a-zA-Z0-9_-]{1,24}$')][string]$BuildId,
    [Parameter(Mandatory)][ValidateRange(1,999)][int]$TestNumber,
    [switch]$Execute
)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$manager = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$local = Join-Path $manager 'local'
$stem = 'studio/v0.1.0/test.{0:D3}' -f $TestNumber
$archive = Join-Path $manager "artifacts/$stem"
$program = Join-Path $archive 'SaberStudio'
$release = Get-Content -LiteralPath (Join-Path $manager "releases/$stem/ARTIFACT.json") -Raw | ConvertFrom-Json
$source = Get-Content -LiteralPath (Join-Path $local "studio-build-receipt-$BuildId.json") -Raw | ConvertFrom-Json
$receipt = Join-Path $local "studio-cleanup-$BuildId.json"
function Confirm-SaberDirectory([string] $Path) {
    $expected = [IO.Path]::GetFullPath($Path)
    if (!$expected.StartsWith($manager + '\',[StringComparison]::OrdinalIgnoreCase)) { throw 'Outside manager' }
    $cursor = $expected
    while ($cursor -ne $manager) {
        $item=Get-Item -LiteralPath $cursor -Force
        if (!$item.PSIsContainer -or ($item.Attributes -band [IO.FileAttributes]::ReparsePoint)) { throw "Unsafe directory $cursor" }
        $cursor = [IO.Path]::GetDirectoryName($cursor)
    }
    if ((Resolve-Path -LiteralPath $expected).Path -ne $expected) { throw 'Path mismatch' }
    $children = @(Get-ChildItem -LiteralPath $expected -File -Recurse -Force)
    foreach ($f in (Get-ChildItem -LiteralPath $expected -Recurse -Force)) {
        if ($f.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Link $($f.Name)" }
    }
    return $children
}
function Get-SaberHash([string]$Path) {
    $inputStream = [IO.File]::OpenRead($Path)
    try { [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($inputStream)) }
    finally { $inputStream.Dispose() }
}
if (!$source.clean -or $source.sourceCommit -ne $release.sourceCommit) { throw 'Build is not archived at this revision' }
$build=Join-Path $local "studio-build/$BuildId"
$cache=Join-Path $local "studio-cache/$BuildId"
$src=Join-Path $build 'SaberStudio'
if ([IO.Path]::GetFullPath($source.candidate) -ne $src) { throw 'Unexpected source directory' }
$files=@(Confirm-SaberDirectory $build)
$null=Confirm-SaberDirectory $program
$manifest=Join-Path $archive 'FILE_HASHES.json'
if ((Get-SaberHash $manifest) -ne $release.fileManifestSha256) {throw 'Changed archive manifest'}
$rows=Get-Content -LiteralPath $manifest -Raw | ConvertFrom-Json
if ($rows.Count -ne $files.Count -or $files.Count -ne $release.files) {throw 'Unlisted build files'}
$seen=[Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
foreach ($r in $rows) {
    if (!$seen.Add($r.path) -or $r.path -match '(^|/)\.\.?(/|$)|^/|[:\\]') { throw 'Unsafe archive entry' }
    foreach($dir in @($src,$program)) {
        $path = [IO.Path]::GetFullPath((Join-Path $dir $r.path))
        if (!$path.StartsWith($dir+'\',[StringComparison]::OrdinalIgnoreCase) -or (Get-SaberHash $path) -ne $r.sha256) { throw "Mismatch for $($r.path)" }
    }
}
$targets=@($build)
if (Test-Path -LiteralPath $cache) {
    $cacheFiles=@(Confirm-SaberDirectory $cache)
    foreach ($file in $cacheFiles) {
        if ($file.Name -notmatch '^(?:[A-Z]+-\d+\.toc|base_library\.zip|PYZ-\d+\.pyz|SaberStudio\.(exe|pkg)|warn-SaberStudio\.txt|xref-SaberStudio\.html|pyimod(?:01_archive|02_importers|03_ctypes|04_pywin32)\.pyc|struct\.pyc)$') { throw "Unrecognized work file $($file.Name)" }
    }
    $files += $cacheFiles
    $targets += $cache
}
$record=[ordered]@{sourceCommit=$release.sourceCommit;archive=$stem;matched=$seen.Count;files=$files.Count;bytes=($files | Measure-Object -Property Length -Sum).Sum;targets=$targets;deleted=@();time=[DateTime]::UtcNow.ToString('o')}
if ($Execute) {
    if (Test-Path -LiteralPath $receipt) { throw 'Existing receipt, check previously completed items' }
    $record | ConvertTo-Json | Set-Content -LiteralPath $receipt -Encoding utf8NoBOM
    foreach($dir in $targets) {
        $resolved=(Resolve-Path -LiteralPath $dir).Path
        if ($resolved -ne $dir -or !$resolved.StartsWith($local+'\',[StringComparison]::OrdinalIgnoreCase)) { throw 'Unexpected path' }
        Remove-Item -LiteralPath $resolved -Recurse -Force
        if (Test-Path -LiteralPath $resolved) { throw "Removal incomplete for $resolved" }
        $record.deleted += $dir
        $record | ConvertTo-Json | Set-Content -LiteralPath $receipt -Encoding utf8NoBOM
    }
}
$record | ConvertTo-Json
