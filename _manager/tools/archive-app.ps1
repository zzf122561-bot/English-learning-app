[CmdletBinding()]
param([ValidateRange(1,999)][int]$TestNumber = 1)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
Set-Location -LiteralPath $repo
$receipt = Get-Content -Raw -LiteralPath (Join-Path $repo '_manager/local/build-app-receipt.json') | ConvertFrom-Json
if (!$receipt.clean -or (git status --porcelain) -or (git rev-parse HEAD).Trim() -ne $receipt.sourceCommit) { throw 'Require matching clean build receipt and source checkout' }
$apk = Join-Path $repo 'app/build/outputs/apk/release/app-release.apk'
if ($receipt.apkPath -ne $apk -or (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash -ne $receipt.apkSha256) { throw 'APK does not match receipt' }
$version = '2.1.0'
$versionCode = 11
$stem = 'saber-v{0}-test.{1:D3}-{2}' -f $version,$TestNumber,$receipt.sourceCommit.Substring(0,7)
$archive = Join-Path $repo ("_manager/artifacts/app/v$version/test.{0:D3}" -f $TestNumber)
$release = Join-Path $repo ("_manager/releases/app/v$version/test.{0:D3}" -f $TestNumber)
if ((Test-Path -LiteralPath $archive) -or (Test-Path -LiteralPath $release)) { throw 'Release sequence exists; never overwrite' }
$sdk = 'D:/CodexData/android-toolchain/android-sdk'
$java = 'D:/CodexData/android-toolchain/jdk-17/bin/java.exe'
$toolsDir = Join-Path $sdk 'build-tools/36.0.0'
$signature = & $java -jar (Join-Path $toolsDir 'lib/apksigner.jar') verify --verbose --print-certs $apk
if ($LASTEXITCODE -ne 0 -or !($signature -match 'v2 scheme.*true')) { throw 'APK v2 verification failed' }
$expectedCert = '1b8799f7712d1de409daf80034dbbf8465c37aa807567f3eb1996ef17179a788'
if (!($signature -match "certificate SHA-256 digest: $expectedCert") -or !($signature -match '^Number of signers: 1$')) { throw 'Signing continuity mismatch' }
& (Join-Path $toolsDir 'zipalign.exe') -c -P 16 4 $apk
if ($LASTEXITCODE -ne 0) { throw 'APK ZIP alignment failure' }
$badging = & (Join-Path $toolsDir 'aapt2.exe') dump badging $apk
$expectedPackage = [regex]::Escape("package: name='com.xuesui.englishapp' versionCode='$versionCode' versionName='$version'")
if ($LASTEXITCODE -ne 0 -or !($badging -match $expectedPackage) -or !($badging -match "minSdkVersion:'29'|sdkVersion:'29'")) { throw 'Package/version/minSdk mismatch' }
if (!($badging -match "^application-label:'saber'$")) { throw 'Incorrect App label' }
$permitted = @('android.permission.INTERNET','android.permission.ACCESS_NETWORK_STATE','com.xuesui.englishapp.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION','android.permission.FOREGROUND_SERVICE','android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK','android.permission.POST_NOTIFICATIONS','android.permission.WAKE_LOCK')
$permissions = @($badging | Where-Object { $_ -match '^uses-permission:' } | ForEach-Object {
    if ($_ -match "name='([^']+)'\s*$") { $Matches[1] } else { throw 'Unrecognized permission record' }
})
if ($permissions | Where-Object { $_ -notin $permitted }) { throw 'Unexpected permission' }
foreach ($required in @('android.permission.INTERNET','android.permission.FOREGROUND_SERVICE','android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK')) {
    if ($required -notin $permissions) { throw "Missing permission $required" }
}
$manifest = @(& (Join-Path $toolsDir 'aapt2.exe') dump xmltree $apk --file AndroidManifest.xml)
if ($LASTEXITCODE -ne 0) { throw 'Cannot inspect Manifest' }
if ($manifest -match 'modelprobe|SpeechGenerationService|mediaProcessing|dataSync|FOREGROUND_SERVICE_DATA_SYNC|FOREGROUND_SERVICE_MEDIA_PROCESSING') { throw 'Retired generation service/permission remains' }
$services = @()
for ($i = 0; $i -lt $manifest.Count; $i++) {
    if ($manifest[$i] -match '^(\s*)E: service(?:\s|$)') {
        $indent = $Matches[1].Length
        $end = $i + 1
        while ($end -lt $manifest.Count) {
            if ($manifest[$end] -match '^(\s*)E:' -and $Matches[1].Length -le $indent) { break }
            $end++
        }
        $block = $manifest[$i..($end - 1)] -join "`n"
        if ($block -match 'com.xuesui.englishapp.media.') {
            if ($block -notmatch 'android:foregroundServiceType[^\r\n]*=(?:\(type 0x11\))?0x0*2(?:\s|$)' -or
                $block -notmatch 'android:stopWithTask[^\r\n]*=(?:false|\(type 0x12\)0x0)(?:\s|$)') { throw 'Media service lifecycle/type mismatch' }
            $services += $block
        }
    }
}
if ($services.Count -ne 1) { throw 'Expected one media playback service' }
$assets = Join-Path $repo 'app/src/main/assets'
$dictionaryManifest = Get-Content -Raw -LiteralPath (Join-Path $assets 'dictionaries/manifest.json') | ConvertFrom-Json
$expected = @{}
foreach ($dictionary in $dictionaryManifest.dictionaries) {
    foreach ($file in (@($dictionary.mdx) + @($dictionary.resources))) {
        $path = 'dictionaries/' + $file.path
        $expected['assets/' + $path] = @{hash=$file.sha256;size=(Get-Item -LiteralPath (Join-Path $assets $path)).Length}
    }
}
$manifestFile = Join-Path $assets 'dictionaries/manifest.json'
$expected['assets/dictionaries/manifest.json'] = @{hash=(Get-FileHash -LiteralPath $manifestFile -Algorithm SHA256).Hash;size=(Get-Item -LiteralPath $manifestFile).Length}
$checks = [Collections.Generic.List[object]]::new()
$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
    $retired = @($zip.Entries | Where-Object { $_.FullName -match '(?i)qwen|gguf|model-probe|assets/models/|libmodel_probe|safetensors|MODEL-NOTICE' })
    if ($retired.Count) { throw 'Retired model/inference entry found in APK' }
    foreach ($name in $expected.Keys) {
        $entry = $zip.GetEntry($name)
        if (!$entry -or $entry.Length -ne $expected[$name].size) { throw "Missing dictionary asset $name" }
        $stream = $entry.Open()
        try { $hash = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($stream)).ToLowerInvariant() } finally { $stream.Dispose() }
        if ($hash -ne $expected[$name].hash) { throw "Dictionary hash mismatch $name" }
        $checks.Add(@{entry=$name;sizeBytes=$entry.Length;sha256=$hash})
    }
    $native = @($zip.Entries | Where-Object { $_.FullName -like 'lib/*/*.so' } | ForEach-Object { $_.FullName })
    if ($native | Where-Object { $_ -notmatch '^lib/(arm64-v8a|armeabi-v7a|x86|x86_64)/libandroidx\.graphics\.path\.so$' }) { throw 'Unexpected native library; no inference JNI is allowed' }
} finally { $zip.Dispose() }
$result = [ordered]@{
    sourceCommit=$receipt.sourceCommit
    buildCompletedUtc=$receipt.completedUtc
    archivedUtc=[DateTime]::UtcNow.ToString('o')
    filename="$stem.apk"
    sizeBytes=(Get-Item -LiteralPath $apk).Length
    sha256=$receipt.apkSha256
    package='com.xuesui.englishapp'
    applicationLabel='saber'
    versionName=$version
    versionCode=$versionCode
    minSdk=29
    features=@{wordMemory='0.9.0';dictionary='0.4.0';media='0.2.0';contracts='1'}
    signature=$signature
    permissions=$permissions
    services=$services
    dictionaryManifest=$dictionaryManifest
    verifiedEntries=$checks
    nativeLibraries=$native
    generationRuntime='absent'
    zip16KiB='passed'
    buildTasks=$receipt.tasks
    deviceAcceptance='pending Android 2.0.0 upgrade, cards/ratings/import, animated navigation, lookup return and media controls'
}
New-Item -ItemType Directory -Force $archive,$release | Out-Null
[IO.File]::Copy($apk,(Join-Path $archive "$stem.apk"),$false)
$result | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath (Join-Path $release 'ARTIFACT.json') -Encoding utf8NoBOM
Write-Output "ARCHIVED: $(Join-Path $archive "$stem.apk")"
Write-Output "SHA256: $($receipt.apkSha256)"
