[CmdletBinding()]
param([string]$Sdk = 'D:\CodexData\pyproject-android-tools\sdk')
$ErrorActionPreference = 'Stop'
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$qa = Join-Path $repo '_manager/local/qa-emulator'
$name = 'saber-qa30'
$port = 5576
$adb = 'D:\CodexData\android-toolchain\android-sdk\platform-tools\adb.exe'
$emu = Join-Path $Sdk 'emulator/emulator.exe'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME = $Sdk
$env:ANDROID_AVD_HOME = Join-Path $qa 'avds'
$env:ANDROID_EMULATOR_HOME = Join-Path $qa 'emulator'
$env:ANDROID_USER_HOME = Join-Path $qa 'user'
foreach ($binary in @($emu, $adb, (Join-Path $Sdk 'system-images/android-30/default/x86_64/system.img'))) {
    if (!(Test-Path -LiteralPath $binary -PathType Leaf)) { throw "Missing $binary" }
}
$devices = & $adb devices
if ($LASTEXITCODE -or $devices -match "emulator-$port\s") { throw 'ADB is unavailable or the QA port is occupied.' }
$avd = Join-Path $env:ANDROID_AVD_HOME "$name.avd"
if (Test-Path -LiteralPath $avd) { throw "Refusing to replace $avd" }
foreach ($dir in @($avd,$env:ANDROID_EMULATOR_HOME,$env:ANDROID_USER_HOME)) {
    [void][IO.Directory]::CreateDirectory($dir)
}
@("avd.ini.encoding=UTF-8","path=$avd",'target=android-30') | Set-Content -LiteralPath (Join-Path $env:ANDROID_AVD_HOME "$name.ini") -Encoding utf8NoBOM
@"
AvdId = $name
avd.ini.displayname = $name
abi.type = x86_64
image.sysdir.1 = system-images/android-30/default/x86_64/
tag.id = default
tag.display = Default
hw.cpu.arch = x86_64
hw.cpu.ncore = 2
hw.lcd.width = 1080
hw.lcd.height = 2160
hw.lcd.density = 420
hw.ramSize = 2048
hw.keyboard = yes
hw.gpu.enabled = yes
hw.gpu.mode = swiftshader_indirect
disk.dataPartition.size = 6442450944
hw.audioInput = no
hw.camera.back = none
hw.camera.front = none
showDeviceFrame = no
fastboot.forceColdBoot = yes
PlayStore.enabled = false
"@ | Set-Content -LiteralPath (Join-Path $avd 'config.ini') -Encoding utf8NoBOM
$proc = Start-Process -FilePath $emu -ArgumentList @('-avd',$name,'-port',$port,'-no-window','-no-audio','-no-snapshot','-gpu','swiftshader_indirect','-no-boot-anim') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $qa 'boot.log') -RedirectStandardError (Join-Path $qa 'error.log') -PassThru
$until = (Get-Date).AddMinutes(4)
while ((Get-Date) -lt $until) {
    if ($proc.HasExited -and $proc.ExitCode) { throw "Emulator failed, inspect $qa/error.log" }
    Start-Sleep -Seconds 3
    $current = & $adb devices
    if ($current -match "emulator-$port\s+device") {
        $id = @(& $adb -s "emulator-$port" emu avd name)[0]
        if ($id -ne $name) { throw 'Different emulator occupies port' }
        if ((& $adb -s "emulator-$port" shell getprop sys.boot_completed) -eq '1') {
            "QA_BOOT_OK $name emulator-$port"
            return
        }
    }
}
throw 'Timed out waiting for Android'
