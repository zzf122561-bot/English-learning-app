$ErrorActionPreference = 'Stop'
$moduleRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$pythonExe = Join-Path $moduleRoot '.local/venv/Scripts/python.exe'
$run = Get-Date -Format 'yyyyMMdd-HHmmss'
$logFolder = Join-Path $moduleRoot '.local/validation'
New-Item -ItemType Directory -Path $logFolder -Force | Out-Null
Push-Location $moduleRoot
try {
    & $pythonExe -X utf8 -m pytest tests -q --junitxml (Join-Path $logFolder "$run.xml") 2>&1 |
        Tee-Object -FilePath (Join-Path $logFolder "$run.txt")
    if ($LASTEXITCODE -ne 0) { throw 'Studio tests failed' }
} finally { Pop-Location }
