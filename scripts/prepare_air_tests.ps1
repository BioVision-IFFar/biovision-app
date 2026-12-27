param([Parameter(Mandatory = $true)][ValidatePattern('^emulator-[0-9]+$')][string]$EmulatorSerial)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$directory = Join-Path $root 'tmp/air-tests'
New-Item -ItemType Directory -Path $directory -Force | Out-Null
# Local test inputs only. Never bundle these photographs in the release APK.
Invoke-WebRequest 'https://raw.githubusercontent.com/ultralytics/ultralytics/main/ultralytics/assets/bus.jpg' -OutFile (Join-Path $directory 'bus.jpg')
# Keith Weller/USDA, public-domain source K5176-3, mirrored by Wikimedia Commons.
Invoke-WebRequest 'https://upload.wikimedia.org/wikipedia/commons/0/0c/Cow_female_black_white.jpg' -OutFile (Join-Path $directory 'cow.jpg')
# COCO128 photo 000000000049; individual image rights are not the model license.
Invoke-WebRequest 'https://github.com/ultralytics/assets/releases/download/v0.0.0/coco128.zip' -OutFile (Join-Path $directory 'coco128.zip')
Expand-Archive -LiteralPath (Join-Path $directory 'coco128.zip') -DestinationPath (Join-Path $directory 'dataset') -Force
Copy-Item -LiteralPath (Join-Path $directory 'dataset/coco128/images/train2017/000000000049.jpg') -Destination (Join-Path $directory 'horse.jpg')
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
$adb = Join-Path $sdk 'platform-tools/adb.exe'
& $adb -s $EmulatorSerial shell mkdir -p /sdcard/Android/data/br.edu.iffar.biovision/files/air-tests
if ($LASTEXITCODE -ne 0) { throw 'Emulator unavailable; install the app on your test emulator first.' }
foreach ($file in 'bus.jpg', 'cow.jpg', 'horse.jpg') {
    & $adb -s $EmulatorSerial push (Join-Path $directory $file) "/sdcard/Android/data/br.edu.iffar.biovision/files/air-tests/$file"
    if ($LASTEXITCODE -ne 0) { throw "Could not transfer $file to the emulator." }
}
