param([string]$EvidenceDirectory = '')
$ErrorActionPreference = 'Stop'
$moduleRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$allowedRoot = [IO.Path]::GetFullPath((Join-Path $moduleRoot '.local'))
if (-not $EvidenceDirectory) { $EvidenceDirectory = Join-Path $allowedRoot 'visuals' }
$evidence = [IO.Path]::GetFullPath($EvidenceDirectory)
if (-not $evidence.StartsWith($allowedRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Office QA is limited to this module .local directory'
}
$word = $null
$doc = $null
try {
    $word = New-Object -ComObject Word.Application
    $word.Visible = $false
    $word.DisplayAlerts = 0
    $word.AutomationSecurity = 3
    $inputFile = Join-Path $evidence 'cards.docx'
    $doc = $word.Documents.Open($inputFile, $false, $true)
    $doc.ExportAsFixedFormat((Join-Path $evidence 'cards-word.pdf'), 17)
    $pageCount = $doc.ComputeStatistics(2)
    Write-Output "Word card pages: $pageCount"
} finally {
    if ($null -ne $doc) { $doc.Close(0); [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($doc) }
    if ($null -ne $word) {
        try { $word.Quit() } catch [Runtime.InteropServices.COMException] { Write-Output 'Word application already closed.' }
        [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($word)
    }
}
$excel = $null
$workbook = $null
try {
    $excel = New-Object -ComObject Excel.Application
    $excel.Visible = $false
    $excel.DisplayAlerts = $false
    $excel.AutomationSecurity = 3
    $workbook = $excel.Workbooks.Open((Join-Path $evidence 'words.xlsx'), 0, $true)
    foreach ($sheet in $workbook.Worksheets) {
        $sheet.PageSetup.Orientation = 2
        $sheet.PageSetup.Zoom = $false
        $sheet.PageSetup.FitToPagesWide = 1
        $sheet.PageSetup.FitToPagesTall = $false
        $sheet.PageSetup.LeftMargin = $excel.InchesToPoints(0.3)
        $sheet.PageSetup.RightMargin = $excel.InchesToPoints(0.3)
        $sheet.PageSetup.PrintArea = $sheet.UsedRange.Address()
    }
    $workbook.ExportAsFixedFormat(0, (Join-Path $evidence 'words-excel.pdf'))
    Write-Output "Excel sheets rendered: $($workbook.Worksheets.Count)"
} finally {
    if ($null -ne $workbook) { $workbook.Close($false); [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($workbook) }
    if ($null -ne $excel) { $excel.Quit(); [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($excel) }
}
