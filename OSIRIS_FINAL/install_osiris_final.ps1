param([Parameter(Mandatory=$true)][string]$BoxIpPort)
$ErrorActionPreference = "Stop"
$Adb = "C:\Users\acywi\AppData\Local\Microsoft\WinGet\Packages\Google.PlatformTools_Microsoft.Winget.Source_8wekyb3d8bbwe\platform-tools\adb.exe"
$Apk = Join-Path $PSScriptRoot "osiris_final.apk"
if (-not (Test-Path $Apk)) { throw "Brak osiris_final.apk" }
if (-not (Test-Path $Adb)) { $Adb = "adb" }
& $Adb connect $BoxIpPort | Out-Null
& $Adb -s $BoxIpPort wait-for-device
& $Adb -s $BoxIpPort install -r -t $Apk
& $Adb -s $BoxIpPort logcat -c
& $Adb -s $BoxIpPort shell monkey -p com.arczi.osiris -c android.intent.category.LEANBACK_LAUNCHER 1
Start-Sleep -Seconds 3
& $Adb -s $BoxIpPort shell dumpsys package com.arczi.osiris | Select-String -Pattern "versionName|versionCode|lastUpdateTime" | Select-Object -First 5
& $Adb -s $BoxIpPort logcat -d -v time *:E | Select-String -Pattern "osiris|AndroidRuntime|StackOverflow" | Select-Object -Last 30
