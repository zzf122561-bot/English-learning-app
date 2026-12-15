# Retire only the two disposable emulator data directories used in the upgrade replay.
[CmdletBinding()]
param([switch]$Execute)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$local = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../local'))
$qa=Join-Path $local 'qa-emulator'
$receipt=Join-Path $local 'qa-emulator/reclaimed.json'
$jobs = @{'android-2.1-device'='saber-21-clean'; 'qa-emulator'='saber-qa30'}
if (@(Get-Process -Name emulator,'qemu-system-*' -ErrorAction SilentlyContinue).Count) {throw 'Stop test device before reclaiming its data'}
if ($Execute) {
    foreach ($name in 'player-results.json','cards.json','test002.json','upgrade-baseline.json','lock.json') {
        $record = Get-Content -LiteralPath (Join-Path $qa "evidence/$name") -Raw | ConvertFrom-Json
        if (!$record) { throw "Missing replay evidence $name" }
        if ($name -eq 'cards.json' -and $record.status -ne 'passed') {throw 'Cards replay pending'}
        if ($name -eq 'player-results.json' -and !$record.collapsedToReading) {throw 'Player replay pending'}
        if ($name -eq 'lock.json' -and !$record.displayOff) {throw 'Lock test pending'}
        if ($name -eq 'test002.json' -and !$record.lookup.singleBack) {throw 'Lookup pending'}
    }
    if (Test-Path -LiteralPath $receipt) {throw 'Do not overwrite an earlier receipt'}
}
$log=[ordered]@{startedUtc=[DateTime]::UtcNow.ToString('o');removed=@();freeBefore=[IO.DriveInfo]::new([IO.Path]::GetPathRoot($local)).AvailableFreeSpace}
foreach ($key in $jobs.Keys) {
    $name=$jobs[$key]
    $base=Join-Path $local $key
    $avds=Join-Path $base 'avds'
    if (!(Test-Path -LiteralPath $avds)) {continue}
    foreach ($dir in @($local,$base,$avds)) {
        if ((Resolve-Path -LiteralPath $dir).Path -ne $dir -or ((Get-Item -LiteralPath $dir -Force).Attributes -band [IO.FileAttributes]::ReparsePoint)) {throw "Unexpected link: $dir"}
    }
    $contents=@(Get-ChildItem -LiteralPath $avds -Force -Recurse)
    foreach ($file in $contents) {
        if ($file.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'AVD contains a link' }
        $child=[IO.Path]::GetRelativePath($avds,$file.FullName).Replace('\','/')
        if ($child -ceq "$name.ini") {continue}
        if ($child -ceq "$name.avd" -and $file.PSIsContainer) {continue}
        if (!$child.StartsWith("$name.avd/",[StringComparison]::Ordinal)) {throw "Foreign emulator: $child"}
        $rel=$child.Substring($name.Length+5)
        if ($file.PSIsContainer) {
            if ($rel -notin 'snapshots','snapshots/default_boot','tmpAdbCmds') { throw "Unknown QA subfolder $rel" }
        } elseif ($rel -notmatch '^(bootcompleted\.ini|cache\.img(\.qcow2)?|config\.ini|emu-launch-params\.txt|emulator-user\.ini|encryptionkey\.img(\.qcow2)?|hardware-qemu\.ini|multiinstance\.lock|qemu-version\.txt|quickbootChoice\.ini|read-snapshot\.txt|userdata-qemu\.img(\.qcow2)?|version_num\.cache|snapshots/default_boot/ram\.img)$') {throw "Unknown emulator file $rel"}
    }
    $cfg=Join-Path $avds "$name.avd/config.ini"
    if (!(Select-String -LiteralPath $cfg -Pattern "^AvdId\s*=\s*$name\s*$" -Quiet)) {throw 'Wrong emulator configuration'}
    $files=@($contents | Where-Object {!$_.PSIsContainer})
    $path=(Resolve-Path -LiteralPath $avds).Path
    if ($path -ne $avds -or !$path.StartsWith($local + '\',[StringComparison]::OrdinalIgnoreCase)) {throw 'AVD path mismatch'}
    $size=($files | Measure-Object -Property Length -Sum).Sum
    if ($Execute) {
        Copy-Item -LiteralPath $cfg -Destination (Join-Path $base "$name-rebuild.ini")
        Remove-Item -LiteralPath $path -Recurse -Force
        if (Test-Path -LiteralPath $path) {throw 'AVD not fully retired'}
        $log.removed += @{name=$name;logicalBytes=$size;files=$files.Count}
        $log['freeAfter']=[IO.DriveInfo]::new([IO.Path]::GetPathRoot($local)).AvailableFreeSpace
        $log | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $receipt -Encoding utf8NoBOM
    }
    Write-Output "$name $($files.Count) files $size logical bytes, execute=$Execute"
}
