# SPDX-FileCopyrightText: 2026 jiangjie
# SPDX-License-Identifier: GPL-3.0-only
#
# Device-switch regression for Sonicraft (headless/background path).
#
# What it does:
#   1. Turns Bluetooth OFF  -> device should fall back to speaker.
#      Expect: virtual_bass_enabled = true  and lowfreqBypass vir = true
#   2. Turns Bluetooth ON   -> device should be the BT headset.
#      Expect: virtual_bass_enabled = false and lowfreqBypass vir = false
#   3. Restores the original Bluetooth state.
#
# Usage:
#   powershell -File tools\verify_device_switch.ps1
#   powershell -File tools\verify_device_switch.ps1 -Serial 323943537391 -WaitSec 10
#
# Notes:
#   - Keep the app running in background (or foreground); both paths are checked.
#   - Requires the debug build (run-as) and the SDK adb (not the old one in PATH).

param(
    [string]$Serial = "323943537391",
    [int]$WaitSec = 8
)

$ErrorActionPreference = "Stop"

$adb = "D:\Development\Android\Sdk\platform-tools\adb.exe"
$pkg = "com.jiangjie.Sonicraft"
$pass = 0
$fail = 0

function Adb {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Args)
    return (& $adb -s $Serial @Args 2>$null | Out-String).Trim()
}

function Assert-Equal {
    param([string]$Name, [string]$Expected, [string]$Actual)
    if ($Actual -eq $Expected) {
        Write-Host ("  [PASS] {0} = {1}" -f $Name, $Actual)
        $script:pass++
    } else {
        Write-Host ("  [FAIL] {0}: expected {1}, got {2}" -f $Name, $Expected, $Actual)
        $script:fail++
    }
}

function Read-Pref {
    param([string]$Key)
    $xml = Adb shell "run-as $pkg cat shared_prefs/sonicraft_settings.xml"
    if ($xml -match "name=`"$Key`" value=`"([^`"]*)`"") { return $Matches[1] }
    return "<missing>"
}

function Read-LastBypass {
    # Returns the last lowfreqBypass line written, e.g. "sec=true dyn=true enh=true vir=false"
    $line = Adb shell "run-as $pkg sh -c 'grep lowfreqBypass files/crash/autostart_diag.txt | tail -n 1'"
    return $line
}

function Get-BypassFlag {
    param([string]$Line, [string]$Flag)
    if ($Line -match "$Flag=(\w+)") { return $Matches[1] }
    return "<missing>"
}

# ---- preflight ----
$devices = (& $adb devices 2>$null | Out-String)
if ($devices -notmatch [regex]::Escape($Serial)) {
    Write-Host "[ERROR] device $Serial not connected"
    exit 2
}

$btBefore = (Adb shell "settings get global bluetooth_on").Trim()
Write-Host ("Bluetooth before test: {0}" -f $btBefore)

# Require the app to be installed and running
$pidOut = Adb shell "pidof $pkg"
if ([string]::IsNullOrWhiteSpace($pidOut)) {
    Write-Host "[WARN] app is not running; starting it for the test"
    Adb shell "am start -n $pkg/.MainActivity" | Out-Null
    Start-Sleep -Seconds 12
}

Write-Host ""
Write-Host "=== 1) Bluetooth OFF -> speaker ==="
Adb shell "svc bluetooth disable" | Out-Null
Start-Sleep -Seconds $WaitSec

$vbSpeaker = Read-Pref "virtual_bass_enabled"
$bypassSpeaker = Read-LastBypass
$virSpeaker = Get-BypassFlag $bypassSpeaker "vir"
Assert-Equal "speaker: virtual_bass_enabled" "true" $vbSpeaker
Assert-Equal "speaker: lowfreqBypass.vir" "true" $virSpeaker
if ($virSpeaker -ne "true") { Write-Host ("         last lowfreqBypass: {0}" -f $bypassSpeaker) }

Write-Host ""
Write-Host "=== 2) Bluetooth ON -> headset ==="
Adb shell "svc bluetooth enable" | Out-Null
Start-Sleep -Seconds ($WaitSec + 4)

$vbBt = Read-Pref "virtual_bass_enabled"
$bypassBt = Read-LastBypass
$virBt = Get-BypassFlag $bypassBt "vir"
Assert-Equal "headset: virtual_bass_enabled" "false" $vbBt
Assert-Equal "headset: lowfreqBypass.vir" "false" $virBt
if ($virBt -ne "false") { Write-Host ("         last lowfreqBypass: {0}" -f $bypassBt) }

# ---- restore ----
if ($btBefore -eq "0") {
    Adb shell "svc bluetooth disable" | Out-Null
}

Write-Host ""
Write-Host ("Result: {0} passed, {1} failed" -f $pass, $fail)
if ($fail -gt 0) { exit 1 } else { exit 0 }
