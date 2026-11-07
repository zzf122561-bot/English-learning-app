$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$cache = Join-Path ([Environment]::GetFolderPath('UserProfile')) '.gradle/caches/modules-2/files-2.1'
function Find-Jar([string]$module, [string]$version = '') {
    $base = Join-Path $cache $module
    if ($version) { $base = Join-Path $base $version }
    $files = @(Get-ChildItem -LiteralPath $base -Recurse -File -Filter '*.jar' | Where-Object { $_.Name -notmatch '-sources|-javadoc' })
    if (-not $files.Count) { throw "Missing cached JVM dependency: $module/$version" }
    return $files[0].FullName
}
$stdlib = Find-Jar 'org.jetbrains.kotlin/kotlin-stdlib' '2.4.10'
$compiler = Find-Jar 'org.jetbrains.kotlin/kotlin-compiler-embeddable' '2.4.10'
$compilerDependencies = @($compiler, $stdlib)
foreach ($module in @('org.jetbrains.kotlin/kotlin-script-runtime','org.jetbrains.kotlin/kotlin-reflect','org.jetbrains.kotlin/kotlin-daemon-embeddable','org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm','org.jetbrains/annotations')) {
    if (Test-Path -LiteralPath (Join-Path $cache $module)) { $compilerDependencies += Find-Jar $module }
}
$junit = Find-Jar 'junit/junit' '4.13.2'
$hamcrest = Find-Jar 'org.hamcrest/hamcrest-core' '1.3'
$compileClasspath = @($stdlib,$junit,$hamcrest) -join [IO.Path]::PathSeparator
$output = Join-Path $repo '_manager/local/host-jvm-tests'
New-Item -ItemType Directory -Path $output -Force | Out-Null
$jar = Join-Path $output 'host-tests.jar'
$sourceFiles = @(
    'app/src/main/java/com/xuesui/englishapp/ReadingRoute.kt',
    'app/src/main/java/com/xuesui/englishapp/InlineReadingRequest.kt',
    'app/src/main/java/com/xuesui/englishapp/LegacyGenerationCleanup.kt',
    'app/src/test/java/com/xuesui/englishapp/ReadingRouteTest.kt',
    'app/src/test/java/com/xuesui/englishapp/InlineReadingRequestTest.kt',
    'app/src/test/java/com/xuesui/englishapp/LegacyGenerationCleanupTest.kt'
) | ForEach-Object { Join-Path $repo $_ }
$java = 'D:/CodexData/android-toolchain/jdk-17/bin/java.exe'
$arguments = @('-cp', ($compilerDependencies -join [IO.Path]::PathSeparator), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', $compileClasspath, '-d', $jar) + $sourceFiles
& $java @arguments
if ($LASTEXITCODE -ne 0) { throw 'Host-only Kotlin compilation failed' }
& $java -cp ($jar + [IO.Path]::PathSeparator + $compileClasspath) org.junit.runner.JUnitCore com.xuesui.englishapp.ReadingRouteTest com.xuesui.englishapp.InlineReadingRequestTest com.xuesui.englishapp.LegacyGenerationCleanupTest
if ($LASTEXITCODE -ne 0) { throw 'Host-only JVM tests failed' }
