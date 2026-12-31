param(
    [Parameter(Mandatory = $true)]
    [string]$BoxIpPort # np. 192.168.1.50:5555
)
$ErrorActionPreference = "Stop"
$Apk = Join-Path $PSScriptRoot "osiris_clean_latest.apk"
if (-not (Test-Path $Apk)) { throw "Brak APK: $Apk" }

adb connect $BoxIpPort | Out-Null
adb -s $BoxIpPort wait-for-device
adb -s $BoxIpPort install -r -t $Apk
adb -s $BoxIpPort shell monkey -p com.arczi.osiris -c android.intent.category.LEANBACK_LAUNCHER 1
adb -s $BoxIpPort shell dumpsys package com.arczi.osiris | Select-String -Pattern "versionName|versionCode|lastUpdateTime" | Select-Object -First 5
