[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Compiler,
    [Parameter(Mandatory)][string]$PayloadRoot,
    [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9_-]{1,32}$')][string]$BuildId
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repoRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$sourceCommit = (& git -C $repoRoot rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0 -or @(& git -C $repoRoot status --porcelain).Count) {
    throw 'Installer builds require a clean local source commit'
}
$payload = [IO.Path]::GetFullPath($PayloadRoot)
$localRoot = [IO.Path]::GetFullPath((Join-Path $repoRoot '_manager/local'))
if (!$payload.StartsWith($localRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Private installer payload must remain in the ignored local directory'
}
$manifest = Get-Content -LiteralPath (Join-Path $payload 'saber-installation.json') -Raw -Encoding UTF8 | ConvertFrom-Json
if ($manifest.managerSourceCommit -ne $sourceCommit) { throw 'Payload must be prepared from this clean source commit' }
$output = Join-Path $localRoot "studio-installer-build/$BuildId"
if (Test-Path -LiteralPath $output) { throw 'Never overwrite an existing installer build' }
New-Item -ItemType Directory -Path $output | Out-Null
$compileLog = Join-Path $output 'compiler.log'
$programRoot = $manifest.programRoot
$script = Join-Path $repoRoot '_manager/installer/SaberStudio.iss'
if ($manifest.installerRevision -notmatch '^setup\.([0-9]{3})$') { throw 'Invalid installer revision' }
$label = $Matches[1]
$revision = [int]$label
if ($revision -lt 1) { throw 'Invalid build number' }
$argsList = @('/Q', "/DSetupLabel=$label", "/DSetupNumber=$revision", "/DPayloadRoot=$payload", "/DProgramRoot=$programRoot", "/DOutputRoot=$output", $script)
& $Compiler @argsList *> $compileLog
$result = $LASTEXITCODE
Get-Content -LiteralPath $compileLog -Tail 12
if ($result -ne 0) { throw "Installer compiler failed; evidence: $compileLog" }
if (@(& git -C $repoRoot status --porcelain).Count -or (& git -C $repoRoot rev-parse HEAD).Trim() -ne $sourceCommit) {
    throw 'Source changed while compiling installer'
}
$exe = Join-Path $output "SaberStudio-0.1.0-Setup.$label-x64.exe"
if (!(Test-Path -LiteralPath $exe)) { throw 'Compiler produced no installer' }
[ordered]@{
    sourceCommit=$sourceCommit; appSourceCommit=$manifest.programSourceCommit;
    revision=$manifest.installerRevision; installer=$exe; bytes=(Get-Item -LiteralPath $exe).Length;
    sha256=(Get-FileHash -LiteralPath $exe -Algorithm SHA256).Hash.ToLowerInvariant();
    compiler=$Compiler; compilerSha256=(Get-FileHash -LiteralPath $Compiler -Algorithm SHA256).Hash.ToLowerInvariant();
    payloadReceiptSha256=(Get-FileHash -LiteralPath (Join-Path $payload 'saber-installation.json') -Algorithm SHA256).Hash.ToLowerInvariant();
    completedUtc=[DateTime]::UtcNow.ToString('o'); status='compiled; installation verification pending'
} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $output 'BUILD.json') -Encoding utf8NoBOM
Write-Output "INSTALLER_BUILT: $exe"
