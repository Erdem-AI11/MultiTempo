param(
    [string]$Serial,
    [string]$Adb = "adb",
    [ValidateSet("before","after")] [string]$Phase = "before",
    [Parameter(Mandatory)] [string]$Scenario,
    [Parameter(Mandatory)] [string]$Route
)
$ErrorActionPreference = "Stop"
$package = "app.multitempo.multitempo"
$devices = @(& $Adb devices | ForEach-Object {
    if ($_ -match '^([^\s]+)\s+device$') { $Matches[1] }
})
if ($LASTEXITCODE) { throw "ADB unavailable." }
if (!$Serial -and $devices.Count -eq 1) { $Serial = $devices[0] }
if (!$Serial -or $Serial -notin $devices) { throw "Select an online device with -Serial." }

function Read-DeviceOutput {
    $lines = & $Adb -s $Serial shell @args
    if ($LASTEXITCODE) { throw "ADB failed: $args" }
    return $lines
}

$version = Read-DeviceOutput dumpsys package $package | Select-String 'versionName=' | Select-Object -First 1
if (!$version) { throw "MultiTempo is not installed." }
$memory = Read-DeviceOutput dumpsys meminfo $package
$pss = [regex]::Match(($memory -join " "), 'TOTAL PSS:\s*(\d+)')
if (!$pss.Success) { throw "Open MultiTempo before collecting memory usage." }
$battery = Read-DeviceOutput dumpsys battery
$report = [ordered]@{
    timestamp = [DateTimeOffset]::Now.ToString("o")
    model = Read-DeviceOutput getprop ro.product.model
    android = Read-DeviceOutput getprop ro.build.version.release
    version = ($version.Line -split "=",2)[1].Trim()
    scenario = $Scenario
    routeReportedByOperator = $Route
    phase = $Phase
    appPssKiB = [long]$pss.Groups[1].Value
    deviceBattery = @($battery | Where-Object { $_ -match '^\s*(level|scale|status|temperature|Charge counter):' })
}
$folder = Join-Path $PSScriptRoot 'measurements'
New-Item -ItemType Directory -Force -Path $folder | Out-Null
$file = Join-Path $folder ("{0}-{1}.json" -f (Get-Date -Format yyyyMMdd-HHmmss-fff),$Phase)
$report | ConvertTo-Json | Set-Content -LiteralPath $file -Encoding UTF8
Write-Output $file
