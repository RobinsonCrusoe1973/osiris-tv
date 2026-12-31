$ErrorActionPreference = 'Continue'

$dev       = '192.168.178.70:5555'
$pkgOsiris = 'com.arczi.osiris'
$outDir    = 'F:\Gry\Osiris\_audit'
$ts        = Get-Date -Format 'yyyyMMdd_HHmmss'
$report    = Join-Path $outDir "full_bench_tivimate_vs_osiris_$ts.txt"
New-Item -ItemType Directory -Path $outDir -Force | Out-Null

$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) {
    $adb = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages" -Filter 'adb.exe' -Recurse -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not $adb) { throw "Nie znaleziono adb.exe" }

& $adb connect $dev | Out-Null
$pkgTivi = (& $adb -s $dev shell "pm list packages" 2>$null |
    ForEach-Object { ($_ -replace '^package:', '').Trim() } |
    Where-Object { $_ -match 'tvplayer|tivimate|ar\.tvplayer' } |
    Select-Object -First 1)

$sb = [System.Text.StringBuilder]::new()
function Add-Hdr([string]$t) { [void]$sb.AppendLine("`n============================================================`n$t`n============================================================") }

Add-Hdr "META"
[void]$sb.AppendLine("TIMESTAMP=$ts | DEVICE=$dev | OSIRIS=$pkgOsiris | TIVIMATE=$pkgTivi | AUDIO_LOCK=FROZEN")

Add-Hdr "SYSTEM_THERMAL"
[void]$sb.AppendLine((& $adb -s $dev shell 'for z in /sys/class/thermal/thermal_zone*; do t=$(cat "$z/type" 2>/dev/null); v=$(cat "$z/temp" 2>/dev/null); echo "$z: $t = $v"; done' 2>$null) -join "`n")

$rows = foreach ($pair in @(@('OSIRIS',$pkgOsiris), @('TIVIMATE',$pkgTivi))) {
    $label = $pair[0]; $pkg = $pair[1]
    if (-not $pkg) { continue }
    $pidRaw = (& $adb -s $dev shell "pidof $pkg" 2>$null).Trim()
    $firstPid = if ($pidRaw) { ($pidRaw -split '\s+')[0] } else { '' }
    $memLines = @(& $adb -s $dev shell "dumpsys meminfo $pkg" 2>$null)
    $memText  = $memLines -join "`n"
    Add-Hdr "APP_MEMINFO_${label}_${pkg}_PID_${pidRaw}"
    [void]$sb.AppendLine((($memLines | Select-Object -First 120) -join "`n"))

    $pss = if ($memText -match 'TOTAL PSS:\s*(\d+)') { "{0:N1}" -f ([double]$Matches[1]/1024) } else { '-' }
    $rss = if ($memText -match 'TOTAL RSS:\s*(\d+)') { "{0:N1}" -f ([double]$Matches[1]/1024) } else { '-' }
    $gl  = if ($memText -match '(?m)^\s*GL mtrack\s+(\d+)') { "{0:N1}" -f ([double]$Matches[1]/1024) } else { '-' }
    $thr = '-'
    if ($firstPid) {
        $st = (& $adb -s $dev shell "cat /proc/$firstPid/status" 2>$null) -join "`n"
        if ($st -match '(?m)^Threads:\s*(\d+)') { $thr = $Matches[1] }
    }
    [PSCustomObject]@{ App=$label; Pkg=$pkg; PID=$pidRaw; PSS_MB=$pss; RSS_MB=$rss; GL_MB=$gl; Threads=$thr }
}

[System.IO.File]::WriteAllText($report, $sb.ToString(), [System.Text.UTF8Encoding]::new($false))
Write-Host "RAPORT: $report"
$rows | Format-Table -AutoSize