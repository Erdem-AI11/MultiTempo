$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$flutter = (Get-Command flutter -ErrorAction SilentlyContinue | Select-Object -First 1).Source
if (-not $flutter) { throw 'Flutter bulunamadi. Flutter stable SDK bin klasorunu PATH listesine ekleyin.' }

function Invoke-Flutter([string[]]$Arguments) {
    & $flutter @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Flutter failed: $($Arguments -join ' ')" }
}

Invoke-Flutter @('doctor', '-v')
if (-not (Test-Path -LiteralPath 'android')) {
    $stage = Join-Path ([IO.Path]::GetTempPath()) ('multitempo_' + [guid]::NewGuid().ToString('N'))
    Invoke-Flutter @('create', '--no-pub', '--platforms=android', '--org=app.multitempo', '--project-name=multitempo', $stage)
    $native = Join-Path $stage 'android'
    $manifest = Join-Path $native 'app/src/main/AndroidManifest.xml'
    $gradle = Join-Path $native 'app/build.gradle.kts'
    $manifestText = [IO.File]::ReadAllText($manifest)
    $gradleText = [IO.File]::ReadAllText($gradle)
    if (-not $manifestText.Contains('android:label="multitempo"') -or
        -not $gradleText.Contains('minSdk = flutter.minSdkVersion')) {
        throw "Android sablonu degismis. Uretilen dosyalari kontrol edin: $stage"
    }
    [IO.File]::WriteAllText($manifest, $manifestText.Replace('android:label="multitempo"', 'android:label="MultiTempo"'))
    [IO.File]::WriteAllText($gradle, $gradleText.Replace('minSdk = flutter.minSdkVersion', 'minSdk = maxOf(28, flutter.minSdkVersion)'))
    Move-Item -LiteralPath $native -Destination (Join-Path $PSScriptRoot 'android')
}
Invoke-Flutter @('pub', 'get')
Invoke-Flutter @('analyze')
Invoke-Flutter @('test')
Invoke-Flutter @('build', 'apk', '--debug')
Write-Host (Join-Path $PSScriptRoot 'build/app/outputs/flutter-apk/app-debug.apk')
