[CmdletBinding()]
param([Parameter(Mandatory)][string]$Package, [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9_-]+$')][string]$RunId)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$source = (Resolve-Path -LiteralPath $Package).Path
$interop = Join-Path $repo '_manager/local/dual-end-interop'
$interopInput = Join-Path $interop 'studio-smoke.saber.zip'
$history = Join-Path $interop 'input-history'
$log = Join-Path $interop "$RunId.log"
$receipt = Join-Path $interop "$RunId.json"
$xmlPath = Join-Path $repo 'feature-03-media/build/test-results/testDebugUnitTest/TEST-com.xuesui.englishapp.media.StudioPackageInteropTest.xml'
if ((Test-Path -LiteralPath $log) -or (Test-Path -LiteralPath $receipt)) { throw 'Preserve an existing verification run' }
New-Item -ItemType Directory -Path $history -Force | Out-Null
if (Test-Path -LiteralPath $interopInput) {
    $oldHash = (Get-FileHash -LiteralPath $interopInput -Algorithm SHA256).Hash.ToLowerInvariant()
    $preserved = Join-Path $history "$oldHash.saber.zip"
    if (!(Test-Path -LiteralPath $preserved)) { Copy-Item -LiteralPath $interopInput -Destination $preserved }
    $previousXml = Join-Path $history "$oldHash.xml"
    if ((Test-Path -LiteralPath $xmlPath) -and !(Test-Path -LiteralPath $previousXml)) { Copy-Item -LiteralPath $xmlPath -Destination $previousXml }
}
$packageHash = (Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash.ToLowerInvariant()
if (![string]::Equals($source, $interopInput, [StringComparison]::OrdinalIgnoreCase)) { Copy-Item -LiteralPath $source -Destination $interopInput -Force }
if ((Get-FileHash -LiteralPath $interopInput -Algorithm SHA256).Hash.ToLowerInvariant() -ne $packageHash) { throw 'Private test copy hash mismatch' }
$env:SABER_STUDIO_INTEROP_PACKAGE = $interopInput.Replace('\','/')
$env:JAVA_HOME = 'D:\CodexData\android-toolchain\jdk-17'
$env:ANDROID_HOME = 'D:\CodexData\android-toolchain\android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:JAVA_TOOL_OPTIONS = '-Djdk.net.hosts.file=' + (Join-Path $repo '_manager/tools/gradle-hosts.txt').Replace('\','/')
$gradle = 'D:\CodexData\android-toolchain\gradle\gradle-9.5.0\bin\gradle.bat'
$gradleArgs = @('--configure-on-demand','--no-daemon','--no-configuration-cache','--max-workers=2',':feature-03-media:testDebugUnitTest','--rerun','--tests','com.xuesui.englishapp.media.StudioPackageInteropTest')
Push-Location $repo
try { & $gradle @gradleArgs *> $log; $testExit = $LASTEXITCODE } finally { Pop-Location }
Get-Content -LiteralPath $log -Tail 25
if ($testExit -ne 0) { throw "Interop failed; see $log" }
[xml]$xml = Get-Content -LiteralPath $xmlPath -Raw
if ([int]$xml.testsuite.tests -ne 1 -or [int]$xml.testsuite.failures -ne 0 -or [int]$xml.testsuite.errors -ne 0 -or [int]$xml.testsuite.skipped -ne 0) { throw 'Expected exactly one executed passing interop test' }
Copy-Item -LiteralPath $xmlPath -Destination (Join-Path $interop "$RunId.xml")
[ordered]@{status='PASS'; sourcePackage=$source; packageBytes=(Get-Item -LiteralPath $source).Length; packageSha256=$packageHash; tests=1; failures=0; errors=0; skipped=0; evidenceLevel='JVM production package validation/storage with fake document gateway; not Android device'; completedUtc=[DateTime]::UtcNow.ToString('o')} | ConvertTo-Json | Set-Content -LiteralPath $receipt -Encoding utf8NoBOM
Write-Output "INTEROP_PASSED: $receipt"
