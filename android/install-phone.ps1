[CmdletBinding(SupportsShouldProcess)]
param()

$ErrorActionPreference = 'Stop'
$apk = Join-Path $PSScriptRoot 'app/build/outputs/apk/arm64/debug/app-arm64-debug.apk'
if (-not (Test-Path -LiteralPath $apk -PathType Leaf)) {
    throw 'Phone APK not found. Build it first with gradlew.bat :app:assembleArm64Debug.'
}

$sdkPath = $null
$localProperties = Join-Path $PSScriptRoot 'local.properties'
if (Test-Path -LiteralPath $localProperties -PathType Leaf) {
    $property = Get-Content -LiteralPath $localProperties |
        Where-Object { $_ -match '^\s*sdk\.dir\s*=' } |
        Select-Object -First 1
    if ($property) {
        $sdkPath = (($property -split '=', 2)[1].Trim()).Replace('\:', ':').Replace('\\', '\')
    }
}

$sdkRoots = @($sdkPath, $env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
if ($env:LOCALAPPDATA) { $sdkRoots += (Join-Path $env:LOCALAPPDATA 'Android/Sdk') }
$adb = $sdkRoots | Where-Object { $_ } | ForEach-Object {
    Join-Path $_ 'platform-tools/adb.exe'
} | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
if (-not $adb) { $adb = (Get-Command adb.exe -ErrorAction SilentlyContinue).Source }
if (-not $adb) {
    throw 'ADB not found. Set sdk.dir in android/local.properties or install Android Platform Tools.'
}

# -d selects a single USB device and refuses when multiple USB devices are attached.
$serial = & $adb -d get-serialno
if ($LASTEXITCODE -ne 0 -or -not $serial) {
    throw 'Connect one phone by USB, unlock it and authorize USB debugging.'
}

Write-Host ("APK built at {0:yyyy-MM-dd HH:mm:ss}" -f (Get-Item -LiteralPath $apk).LastWriteTime)
if ($PSCmdlet.ShouldProcess($serial, 'Update GBA Studio and keep existing app data')) {
    Write-Host 'If the phone asks to allow the installation, confirm it on the phone.'
    & $adb -s $serial install --no-streaming -r -t $apk
    if ($LASTEXITCODE -ne 0) { throw 'ADB did not install the APK. Check the phone and the error above.' }

    $installed = & $adb -s $serial shell pm path com.gbastudio.android
    if ($LASTEXITCODE -ne 0 -or $installed -notmatch '^package:') {
        throw 'ADB reported success, but the installed package could not be verified.'
    }
    Write-Host 'GBA Studio updated. Existing app data was kept.'
}
