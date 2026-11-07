[CmdletBinding()]
param([switch]$Apply)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$prefix = $repo + [IO.Path]::DirectorySeparatorChar
$recovery = Join-Path $repo '_manager/backups/dual-end-20261107/pre-refactor.bundle'
if (-not (Test-Path -LiteralPath $recovery -PathType Leaf)) { throw 'Missing pre-refactor Git recovery bundle' }

# Exact generated/runtime locations approved for retirement. No user documents, active
# vocabulary, dictionary sources, signing locations, Kokoro resources, or worktrees.
$retiredDirectories = @(
    '_manager/local/tts-apk',
    '_manager/local/tts-models',
    '_manager/local/app-archive-check',
    '_manager/local/reading-route-test',
    '_manager/local/pc-tts-audition/pocket-env',
    '_manager/local/pc-tts-audition/models/pocket',
    'app/src/main/assets/models',
    '_manager/probes/tts-device/app/src/main/assets/models',
    '_manager/probes/tts-device/app/build',
    '_manager/probes/tts-device/.gradle',
    'experiments/tts-device-probe/build',
    'experiments/tts-device-probe/.cxx'
)
$preservedApks = @(
    '_manager/artifacts/app/v0.2.0/accepted/EnglishApp-v0.2.0-accepted-088366c.apk',
    '_manager/artifacts/app/v0.3.0/test.002/EnglishApp-v0.3.0-test.002-6010e73.apk'
) | ForEach-Object { [IO.Path]::GetFullPath((Join-Path $repo $_)) }

function Get-ScopedPath([string]$relative) {
    $full = [IO.Path]::GetFullPath((Join-Path $repo $relative))
    if (-not $full.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase) -or $full -eq $repo) { throw "Outside repository: $relative" }
    if (Test-Path -LiteralPath $full) {
        $item = Get-Item -LiteralPath $full -Force
        if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Top-level target is a link: $relative" }
    }
    return $full
}

$items = [Collections.Generic.List[object]]::new()
foreach ($relative in $retiredDirectories) {
    $full = Get-ScopedPath $relative
    if (Test-Path -LiteralPath $full -PathType Container) {
        $files = @(Get-ChildItem -LiteralPath $full -Recurse -File -Force)
        $total = ($files | Measure-Object -Property Length -Sum).Sum
        $items.Add([pscustomobject]@{path=$relative;kind='generated-directory';bytes=[long]$total;fileCount=$files.Count;releaseRecord=$null;sha256=$null})
    }
}
# Only known pre-2.0 candidates. Never delete future/current candidate versions by wildcard.
$retiredVersions = @('v0.2.1','v0.3.0','v1.0.0','v1.1.0','v1.2.0','v1.3.0','v1.4.0')
foreach ($version in $retiredVersions) {
    $dir = Get-ScopedPath "_manager/artifacts/app/$version"
    if (-not (Test-Path -LiteralPath $dir)) { continue }
    foreach ($apk in Get-ChildItem -LiteralPath $dir -Recurse -File -Filter '*.apk') {
        if ($apk.FullName -in $preservedApks) { continue }
        $relative = [IO.Path]::GetRelativePath($repo, $apk.FullName).Replace('\','/')
        $candidate = $apk.Directory.Name
        $record = "_manager/releases/app/$version/$candidate/RELEASE.md"
        if (-not (Test-Path -LiteralPath (Get-ScopedPath $record))) { throw "Missing release history for $relative" }
        $hash = (Get-FileHash -LiteralPath $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
        $items.Add([pscustomobject]@{path=$relative;kind='retired-test-apk';bytes=$apk.Length;fileCount=1;releaseRecord=$record;sha256=$hash})
    }
}
foreach ($preserved in $preservedApks) {
    if (-not (Test-Path -LiteralPath $preserved -PathType Leaf)) { throw "Protected accepted APK missing: $preserved" }
}
$manifest = Join-Path $repo '_manager/local/retired-generation-cleanup.json'
$result = [ordered]@{date=[DateTime]::UtcNow.ToString('o');applied=[bool]$Apply;scope='user-approved retired generation resources and pre-2.0 unpromoted candidates';items=$items;preservedApks=$preservedApks}
if ($Apply) {
    if (Test-Path -LiteralPath $manifest) {
        $previous = Get-Content -LiteralPath $manifest -Raw | ConvertFrom-Json
        $items = $previous.items
        $result.items = $items
        $result.date = $previous.date
    }
    $result.completed = $false
    # Inventory is durable before mutation. Remove-Item stays in this PowerShell process;
    # paths were resolved and checked above, and each operation uses LiteralPath.
    $result | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $manifest -Encoding utf8NoBOM
    foreach ($item in $items) {
        $full = Get-ScopedPath $item.path
        if ($item.kind -eq 'generated-directory') {
            if ($item.path -notin $retiredDirectories) { throw 'Unexpected directory in saved cleanup manifest' }
            if (Test-Path -LiteralPath $full) { Remove-Item -LiteralPath $full -Recurse -Force }
        } else {
            if ($full -in $preservedApks -or $item.path -notmatch '^_manager/artifacts/app/(v0\.2\.1|v0\.3\.0|v1\.0\.0|v1\.1\.0|v1\.2\.0|v1\.3\.0|v1\.4\.0)/test\.[0-9]+/[^/]+\.apk$') { throw 'Unexpected artifact in saved cleanup manifest' }
            if (Test-Path -LiteralPath $full) {
                if ((Get-FileHash -LiteralPath $full -Algorithm SHA256).Hash -ne $item.sha256) { throw 'Artifact changed since inventory' }
                Remove-Item -LiteralPath $full -Force
            }
            $note = "`n## 2026-11-08 产物清理追加记录`n`n已按用户本次双端重构与直接清理授权删除未提升正式版的旧测试 APK。文件：$([IO.Path]::GetFileName($full))；大小：$($item.bytes)；SHA-256：$($item.sha256)。原历史构建/验收结论不变，旧下载路径现不可用。Git/发布证据保留；不承诺无旧模型时原样运行旧 Qwen 版本。`n"
            $recordPath = Get-ScopedPath $item.releaseRecord
            if ((Get-Content -LiteralPath $recordPath -Raw) -notmatch '## 2026-11-08 产物清理追加记录') {
                Add-Content -LiteralPath $recordPath -Value $note -Encoding utf8NoBOM -NoNewline
            }
        }
    }
    $result.completed = $true
    $result | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath $manifest -Encoding utf8NoBOM
}
$result | ConvertTo-Json -Depth 6
