[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$projectRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$sourceRoot = [System.IO.Path]::GetFullPath((Join-Path $projectRoot 'dictionary-users'))
$assetRoot = [System.IO.Path]::GetFullPath((Join-Path $projectRoot 'app\src\main\assets'))
$targetRoot = [System.IO.Path]::GetFullPath((Join-Path $assetRoot 'dictionaries'))
$operationId = [Guid]::NewGuid().ToString('N')
$stagingRoot = [System.IO.Path]::GetFullPath((Join-Path $assetRoot ".dictionary-assets-staging-$operationId"))
$backupRoot = [System.IO.Path]::GetFullPath((Join-Path $assetRoot ".dictionary-assets-backup-$operationId"))

function Assert-ManagedAssetPath {
    param([Parameter(Mandatory)][string] $Path)

    $fullPath = [System.IO.Path]::GetFullPath($Path)
    $prefix = $assetRoot.TrimEnd([System.IO.Path]::DirectorySeparatorChar) + [System.IO.Path]::DirectorySeparatorChar
    if (-not $fullPath.StartsWith($prefix, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "Refusing unmanaged asset path: $fullPath"
    }
    if ($fullPath.Equals($assetRoot, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "Refusing to operate on the asset root itself"
    }
    return $fullPath
}

function Assert-ExpectedHash {
    param(
        [Parameter(Mandatory)][string] $Path,
        [Parameter(Mandatory)][string] $Expected
    )

    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        throw "Missing private dictionary input: $Path"
    }
    $actual = (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash
    if (-not $actual.Equals($Expected, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "Dictionary hash mismatch: $Path`nExpected: $Expected`nActual:   $actual"
    }
}

$dictionaries = @(
    [ordered]@{
        id = 'builtin.collins-advanced-bilingual'
        displayName = '柯林斯高阶英汉双解学习词典'
        sourceDirectory = '柯林斯双解学习词典'
        assetDirectory = 'collins-advanced-bilingual'
        mdx = [ordered]@{
            fileName = '柯林斯高阶英汉双解学习词典（好看）.mdx'
            sha256 = '14843F7E443FB1CDACC94145C9AE68879A582F13FA68399D21CAA5768A704C10'
        }
        resources = @(
            [ordered]@{
                fileName = '柯林斯高阶英汉双解学习词典（好看）.mdd'
                sha256 = '15A1668EAB08DBAD960C942CB99A7842AC8C7B77736A1936A4E77FD00FE6ED6C'
            }
        )
    },
    [ordered]@{
        id = 'builtin.oxford-ald9-en-en'
        displayName = 'Oxford Advanced Learner''s Dictionary 9'
        sourceDirectory = '牛津9英英(推荐)'
        assetDirectory = 'oxford-ald9-en-en'
        mdx = [ordered]@{
            fileName = 'Oxford ALD_9th_En-En.mdx'
            sha256 = '8E140C288D9F8D195F707F1297ADD0233E9CB44C31DC0BBCFEB46063C99C24BE'
        }
        resources = @(
            [ordered]@{
                fileName = 'Oxford ALD_9th_En-En.mdd'
                sha256 = '4ED26627CD7FC26916CA23CF9A3AF44FD03710EECFCDDC8607B2717C1AAF1BAE'
            }
        )
    }
)

[void](Assert-ManagedAssetPath -Path $targetRoot)
[void](Assert-ManagedAssetPath -Path $stagingRoot)
[void](Assert-ManagedAssetPath -Path $backupRoot)

if (-not (Test-Path -LiteralPath $sourceRoot -PathType Container)) {
    throw "Missing private dictionary directory: $sourceRoot"
}
$inputs = [ordered]@{}
$items = foreach ($dict in $dictionaries) {
    $dir = Join-Path $sourceRoot $dict.sourceDirectory
    $refs = @(foreach ($spec in (@($dict.mdx) + @($dict.resources))) {
        $source = Join-Path $dir $spec.fileName
        Assert-ExpectedHash -Path $source -Expected $spec.sha256
        $relative = "$($dict.assetDirectory)/$($spec.fileName)"
        $inputs[$relative] = @{source=$source; expected=$spec.sha256}
        [ordered]@{path=$relative; sha256=$spec.sha256.ToLowerInvariant()}
    })
    [ordered]@{id=$dict.id; displayName=$dict.displayName; mdx=$refs[0]; resources=@($refs | Select-Object -Skip 1)}
}
$json = ([ordered]@{schemaVersion=1; dictionaries=@($items)} | ConvertTo-Json -Depth 8) + [Environment]::NewLine
$existingManifest = Join-Path $targetRoot 'manifest.json'
if (Test-Path -LiteralPath $targetRoot) {
    $content = @(Get-ChildItem -LiteralPath $targetRoot -Force -Recurse)
    if ((Get-Item -LiteralPath $targetRoot -Force).Attributes -band [IO.FileAttributes]::ReparsePoint -or
        @($content | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }).Count) {
        throw 'Unexpected link inside managed dictionary assets'
    }
    $existingFiles = @($content | Where-Object { !$_.PSIsContainer })
    foreach ($item in $existingFiles) {
        $key = [IO.Path]::GetRelativePath($targetRoot,$item.FullName).Replace('\','/')
        if ($key -cne 'manifest.json' -and !$inputs.Contains($key)) { throw "Unknown managed asset: $key" }
    }
    $same = (Test-Path -LiteralPath $existingManifest -PathType Leaf) -and [IO.File]::ReadAllText($existingManifest) -ceq $json
    if ($same) {
        foreach ($key in $inputs.Keys) {
            $file = Join-Path $targetRoot $key
            if (!(Test-Path -LiteralPath $file -PathType Leaf) -or
                (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $inputs[$key].expected) { $same = $false; break }
        }
    }
    if ($same) { Write-Output 'DICTIONARY_ASSETS_VERIFIED: inputs and staged hashes match, no copies'; return }
}
[void][IO.Directory]::CreateDirectory($stagingRoot)
$targetMovedToBackup = $false
try {
    foreach ($key in $inputs.Keys) {
        $outFile = Join-Path $stagingRoot $key
        [void][IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($outFile))
        Copy-Item -LiteralPath $inputs[$key].source -Destination $outFile
        Assert-ExpectedHash -Path $outFile -Expected $inputs[$key].expected
    }
    [IO.File]::WriteAllText((Join-Path $stagingRoot 'manifest.json'), $json, [Text.UTF8Encoding]::new($false))
    if (Test-Path -LiteralPath $targetRoot) {
        Move-Item -LiteralPath $targetRoot -Destination $backupRoot
        $targetMovedToBackup = $true
    }
    Move-Item -LiteralPath $stagingRoot -Destination $targetRoot

    if ($targetMovedToBackup -and (Test-Path -LiteralPath $backupRoot)) {
        [void](Assert-ManagedAssetPath -Path $backupRoot)
        Remove-Item -LiteralPath $backupRoot -Recurse -Force
    }
} catch {
    if (Test-Path -LiteralPath $stagingRoot) {
        [void](Assert-ManagedAssetPath -Path $stagingRoot)
        Remove-Item -LiteralPath $stagingRoot -Recurse -Force
    }
    if ($targetMovedToBackup -and -not (Test-Path -LiteralPath $targetRoot) -and (Test-Path -LiteralPath $backupRoot)) {
        Move-Item -LiteralPath $backupRoot -Destination $targetRoot
    }
    throw
}

$manifestHash = (Get-FileHash -LiteralPath (Join-Path $targetRoot 'manifest.json') -Algorithm SHA256).Hash
Write-Host "Prepared 2 built-in dictionaries under $targetRoot"
Write-Host "Manifest SHA-256: $manifestHash"
