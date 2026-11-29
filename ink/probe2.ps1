# Диагностика Microsoft.Ink.dll: какие типы доступны
$inkDll = "C:\Program Files\Common Files\Microsoft Shared\INK\Microsoft.Ink.dll"

$asm = [System.Reflection.Assembly]::LoadFrom($inkDll)
Write-Output ("assembly: " + $asm.FullName)

try {
    $types = $asm.GetTypes()
    Write-Output ("types loaded: " + $types.Count)
    $types | Where-Object { $_.FullName -match "Point|Ink$|InkAnalyzer|Stroke|Recognizer" } |
        ForEach-Object { Write-Output ("  " + $_.FullName) }
} catch [System.Reflection.ReflectionTypeLoadException] {
    Write-Output "GetTypes FAILED (partial load)"
    $ex = $_.Exception
    $ex.Types | Where-Object { $_ -ne $null } | ForEach-Object { Write-Output ("  loaded: " + $_.FullName) } |
        Select-Object -First 15
    Write-Output "--- missing dependencies:"
    $ex.LoaderExceptions | ForEach-Object { Write-Output ("  " + $_.Message) } | Select-Object -First 10
}
