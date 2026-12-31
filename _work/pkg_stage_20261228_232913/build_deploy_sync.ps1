param(
    [string[]]$Files = @('MainActivity.kt', 'PlayerActivity.kt'),
    [switch]$SkipBuild,
    [switch]$SkipInstall
)
$ErrorActionPreference = 'Stop'
$lab   = 'F:\Gry\Osiris_LAB'
$clean = 'F:\Gry\osiris'
$dev   = '192.168.178.70:5555'

if (-not $SkipBuild) {
    Set-Location $lab
    & 'C:\Users\acywi\.gradle\wrapper\dists\gradle-8.13-bin\extracted\gradle-8.13\bin\gradle.bat' :app:assembleDebug --offline
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed ($LASTEXITCODE)" }
}

if (-not $SkipInstall) {
    $apk = "$lab\app\build\outputs\apk\debug\app-debug.apk"
    adb -s $dev install -r -t $apk
    if ($LASTEXITCODE -ne 0) { throw "adb install failed ($LASTEXITCODE)" }
    adb -s $dev shell am force-stop com.arczi.osiris
    adb -s $dev shell monkey -p com.arczi.osiris -c android.intent.category.LEANBACK_LAUNCHER 1
}

foreach ($f in $Files) {
    $src = "$lab\app\src\main\java\com\arczi\osiris\$f"
    $dst = "$clean\app\src\main\java\com\arczi\osiris\$f"
    if (-not (Test-Path $src)) { throw "Brak pliku zrodlowego: $src" }
    Copy-Item $src $dst -Force
    $h1 = (Get-FileHash $src -Algorithm SHA256).Hash
    $h2 = (Get-FileHash $dst -Algorithm SHA256).Hash
    if ($h1 -ne $h2) { throw "Blad synchronizacji $f" }
    "{0}: SYNC OK ({1})" -f $f, $h2.Substring(0,8)
}
