# Starts the round 200dp emulator, installs the newest APK from dist/ and opens Local Chat.
# Requires Android SDK (emulator + platform-tools) and an AVD. No absolute paths are hard-coded.
$ErrorActionPreference = 'Stop'

function Find-Sdk {
    foreach ($candidate in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, "$env:LOCALAPPDATA\Android\Sdk", 'C:\Android\sdk')) {
        if ($candidate -and (Test-Path (Join-Path $candidate 'emulator\emulator.exe'))) { return $candidate }
    }
    throw 'Android SDK not found. Set ANDROID_HOME (or ANDROID_SDK_ROOT) first.'
}

$sdk = Find-Sdk
$avdHome = if ($env:ANDROID_AVD_HOME) { $env:ANDROID_AVD_HOME } else { Join-Path $env:USERPROFILE '.android\avd' }
$avdName = if ($env:NEARCHAT_AVD) { $env:NEARCHAT_AVD } else { 'NearChat' }

if (-not (Test-Path (Join-Path $avdHome "$avdName.ini"))) {
    throw "AVD '$avdName' not found under $avdHome. Create one first or set NEARCHAT_AVD."
}

$env:ANDROID_AVD_HOME = $avdHome

Get-Process qemu-system-x86_64-headless, emulator -ErrorAction SilentlyContinue | Stop-Process -Force
Start-Sleep -Seconds 1

Write-Host "Starting emulator '$avdName' ..."
Start-Process -FilePath (Join-Path $sdk 'emulator\emulator.exe') -ArgumentList @(
    '-avd', $avdName,
    '-no-snapshot',
    '-no-boot-anim',
    '-gpu', 'swiftshader_indirect',
    '-no-audio',
    '-memory', '1536',
    '-no-metrics'
) -WorkingDirectory (Join-Path $sdk 'emulator')

$adb = Join-Path $sdk 'platform-tools\adb.exe'
& $adb wait-for-device
Write-Host 'Waiting for Android to finish booting (about 2-3 minutes)...'
& $adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'

$apk = Get-ChildItem (Join-Path $PSScriptRoot 'dist') -Filter '*.apk' -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $apk) { throw 'No APK found in dist/. Build one with: gradlew :app:assembleDebug' }

Write-Host "Installing $($apk.Name) ..."
& $adb install -r $apk.FullName

Write-Host 'Launching Local Chat ...'
& $adb shell am start -n com.nearchat/.MainActivity

Write-Host ''
Write-Host 'Emulator is ready. Closing this window does not stop the emulator window.'
Read-Host 'Press Enter to close this window'
