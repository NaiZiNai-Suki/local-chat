$ErrorActionPreference = 'Stop'
$env:ANDROID_HOME = 'C:\Android\sdk'
$env:ANDROID_AVD_HOME = 'E:\Android\avd'

Get-Process qemu-system-x86_64-headless, emulator -ErrorAction SilentlyContinue | Stop-Process -Force
Start-Sleep -Seconds 1

Write-Host 'Starting emulator window (NearChat, 200dp round)...'
Start-Process -FilePath "$env:ANDROID_HOME\emulator\emulator.exe" -ArgumentList @(
    '-avd', 'NearChat',
    '-no-snapshot',
    '-no-boot-anim',
    '-gpu', 'swiftshader_indirect',
    '-no-audio',
    '-memory', '1536',
    '-no-metrics'
) -WorkingDirectory "$env:ANDROID_HOME\emulator"

$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
& $adb wait-for-device
Write-Host 'Waiting for Android to finish booting (about 2-3 minutes)...'
& $adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'

Write-Host 'Installing Local Chat 1.5...'
& $adb install -r 'E:\Local_Caht\dist\localchat-1.5-debug.apk'

Write-Host 'Launching Local Chat...'
& $adb shell am start -n com.nearchat/.MainActivity

Write-Host ''
Write-Host 'Emulator is ready. Keep this window open; closing it will stop the emulator.'
Read-Host 'Press Enter to close this window (emulator keeps running in its own window)'
