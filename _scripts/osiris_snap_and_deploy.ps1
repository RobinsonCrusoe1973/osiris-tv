param(
    [switch]$SkipBuild,
    [switch]$SkipDeploy
)

$ErrorActionPreference = 'Stop'

$proj     = 'F:\Gry\Osiris'
$src      = Join-Path $proj 'app\src\main\java\com\arczi\osiris'
$tmpDir   = Join-Path $proj '_local_env\tmp'
$ts       = Get-Date -Format 'yyyyMMdd_HHmmss'
$snapDir  = Join-Path $proj "_snapshots\snap_$ts"
$dev      = '192.168.178.70:5555'
$gradle813 = 'F:\AndroidSdkData\.gradle\wrapper\dists\gradle-8.13-bin\5xuhj0ry160q40clulazy9h7d\gradle-8.13\bin\gradle.bat'

New-Item -ItemType Directory -Path $tmpDir, (Join-Path $snapDir 'src'), (Join-Path $snapDir 'adb') -Force | Out-Null

# 1. Build offline (tor audio zamrozony, bez ingerencji w kod)
if (-not $SkipBuild) {
    $env:GRADLE_USER_HOME = 'F:\AndroidSdkData\.gradle'
    $env:GRADLE_OPTS      = '-Xmx3g -XX:MaxMetaspaceSize=1g'
    $env:TMP              = $tmpDir
    $env:TEMP             = $tmpDir
    Push-Location $proj
    try { & $gradle813 -p $proj assembleDebug --offline --no-daemon } finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { throw "Gradle assembleDebug zakonczyl sie bledem ($LASTEXITCODE)" }
}

# 2. Wykrycie adb.exe
$adbCmd = Get-Command adb -ErrorAction SilentlyContinue
$adb = if ($adbCmd) { $adbCmd.Source } else {
    @(
        "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\Google.PlatformTools_Microsoft.Winget.Source_8wekyb3d8bbwe\platform-tools\adb.exe",
        'F:\AndroidSdkData\platform-tools\adb.exe',
        "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
    ) | Where-Object { Test-Path $_ } | Select-Object -First 1
}
if (-not $adb) {
    $adb = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages" -Filter 'adb.exe' -Recurse -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
}

# 3. Deploy + restart aplikacji przez Leanback Launcher
$pidNow = ''
if (-not $SkipDeploy -and $adb) {
    $apk = Join-Path $proj 'app\build\outputs\apk\debug\app-debug.apk'
    if (-not (Test-Path $apk)) { throw "Brak APK: $apk" }
    & $adb connect $dev | Out-Null
    & $adb -s $dev install -r -d $apk
    & $adb -s $dev shell am force-stop com.arczi.osiris
    & $adb -s $dev shell monkey -p 'com.arczi.osiris' -c android.intent.category.LEANBACK_LAUNCHER 1
    Start-Sleep -Seconds 3
}

# 4. Snapshot zrodel + stanu ADB + hashy
Copy-Item (Join-Path $src '*.kt') (Join-Path $snapDir 'src') -Force

$manifest = @(
    "TIMESTAMP=$ts"
    "PROJECT=$proj"
    "AUDIO_LOCK=FROZEN"
    "DEVICE=$dev"
    "ADB=$(if ($adb) { $adb } else { 'NOT_FOUND' })"
)

if ($adb) {
    & $adb connect $dev | Out-Null
    $pidNow = (& $adb -s $dev shell "pidof com.arczi.osiris" 2>$null).Trim()
    $manifest += "PID=$pidNow"

    & $adb -s $dev shell "dumpsys activity activities" |
        Select-String -Pattern 'com\.arczi\.osiris|topResumedActivity' |
        Out-File (Join-Path $snapDir 'adb\top_activity.txt') -Encoding utf8

    & $adb -s $dev logcat -d -v brief |
        Select-String -Pattern 'com\.arczi\.osiris|AndroidRuntime|FATAL' |
        Select-Object -Last 80 |
        Out-File (Join-Path $snapDir 'adb\logcat_tail.txt') -Encoding utf8

    $favDump = & $adb -s $dev shell "run-as com.arczi.osiris cat shared_prefs/osiris_favorites_prefs.xml" 2>$null
    if ($LASTEXITCODE -eq 0 -and $favDump) {
        $favDump | Out-File (Join-Path $snapDir 'adb\osiris_favorites_prefs.xml') -Encoding utf8
        $manifest += "FAV_PREFS=SAVED"
    } else {
        $manifest += "FAV_PREFS=SKIPPED_OR_NO_RUNAS"
    }
}

$hashes = Get-ChildItem (Join-Path $snapDir 'src') -Filter '*.kt' | Sort-Object Name |
    ForEach-Object { "{0}  {1}" -f (Get-FileHash $_.FullName -Algorithm SHA256).Hash.Substring(0,16), $_.Name }
$manifest += '--- KT_SHA256_16 ---'
$manifest += $hashes

[System.IO.File]::WriteAllLines((Join-Path $snapDir 'manifest.txt'), $manifest, [System.Text.UTF8Encoding]::new($false))
Write-Host "SNAPSHOT=$snapDir"
if ($pidNow) { Write-Host "PID=$pidNow" }