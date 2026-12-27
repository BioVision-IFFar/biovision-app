param([Parameter(Mandatory = $true)][ValidatePattern('^emulator-[0-9]+$')][string]$EmulatorSerial)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$directory = Join-Path $root 'tmp/share-tests'
New-Item -ItemType Directory -Path $directory -Force | Out-Null
# AndroidX Media 1.5.1 test input, not a release asset.
Invoke-WebRequest 'https://raw.githubusercontent.com/androidx/media/1.5.1/libraries/test_data/src/test/assets/media/mp3/bear-id3.mp3' -OutFile (Join-Path $directory 'bear.mp3')
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
$adb = Join-Path $sdk 'platform-tools/adb.exe'
& $adb -s $EmulatorSerial shell mkdir -p /sdcard/Android/data/br.edu.iffar.biovision/files/share-tests
if ($LASTEXITCODE -ne 0) { throw 'Install the app on your test emulator first.' }
& $adb -s $EmulatorSerial push (Join-Path $directory 'bear.mp3') '/sdcard/Android/data/br.edu.iffar.biovision/files/share-tests/bear.mp3'
if ($LASTEXITCODE -ne 0) { throw 'Could not transfer the MP3 to the emulator.' }
