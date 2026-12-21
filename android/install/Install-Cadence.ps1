<#
  Install Cadence on an Android phone from a Windows PC over ADB.

  Why: Google Play Protect blocks installing apps that use the Accessibility permission
  when the APK comes from a browser, chat app or file manager ("App blocked to protect
  your device"). Cadence needs Accessibility to tap for you. Installing over ADB (USB
  debugging) is the route Google keeps open for people installing their own apps.

  What it does:
    1. Uses adb from PATH, or downloads Google's platform-tools once into
       %LOCALAPPDATA%\Cadence\platform-tools.
    2. Waits for your phone (USB, or Wi-Fi with -Wireless).
    3. Installs/updates the Cadence APK next to this script (or -Apk <path>).
    4. Allows Cadence's restricted settings, optionally turns on its Accessibility
       service, and opens the app.

  Usage: double-click Install-Cadence.bat, or
    powershell -ExecutionPolicy Bypass -File Install-Cadence.ps1 [-Apk path] [-Wireless] [-SkipAccessibility]
#>
[CmdletBinding()]
param(
    [string]$Apk,
    [switch]$Wireless,
    [switch]$SkipAccessibility
)

$ErrorActionPreference = 'Stop'
$Package = 'dev.cadence.clicker'
$Service = 'dev.cadence.clicker/dev.cadence.clicker.service.ClickerAccessibilityService'
$Activity = 'dev.cadence.clicker/.MainActivity'

function Say([string]$text, [string]$color = 'Gray') { Write-Host $text -ForegroundColor $color }
function Step([string]$text) { Write-Host ''; Write-Host "> $text" -ForegroundColor Magenta }
function Fail([string]$text) { Write-Host ''; Write-Host $text -ForegroundColor Red; Read-Host 'Press Enter to close'; exit 1 }

Write-Host ''
Write-Host '  Cadence - Android installer' -ForegroundColor White
Write-Host '  Installs over USB debugging so Play Protect does not block it.' -ForegroundColor DarkGray

# ---- 1. adb --------------------------------------------------------------------------
Step 'Finding adb'
$adb = $null
$onPath = Get-Command adb -ErrorAction SilentlyContinue
if ($onPath) { $adb = $onPath.Source }
$localTools = Join-Path $env:LOCALAPPDATA 'Cadence\platform-tools'
if (-not $adb -and (Test-Path (Join-Path $localTools 'adb.exe'))) { $adb = Join-Path $localTools 'adb.exe' }
if (-not $adb) {
    Say 'adb not found. Downloading Google platform-tools (about 7 MB, one time)...'
    $zip = Join-Path $env:TEMP 'cadence-platform-tools.zip'
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    try {
        Invoke-WebRequest -UseBasicParsing -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip
    } catch { Fail "Couldn't download platform-tools: $($_.Exception.Message)" }
    $dest = Join-Path $env:LOCALAPPDATA 'Cadence'
    New-Item -ItemType Directory -Force -Path $dest | Out-Null
    Expand-Archive -Path $zip -DestinationPath $dest -Force
    Remove-Item $zip -Force
    $adb = Join-Path $localTools 'adb.exe'
}
Say "Using $adb" 'DarkGray'

function Adb { & $adb @args 2>&1 }

# ---- 2. APK --------------------------------------------------------------------------
Step 'Finding the Cadence APK'
if (-not $Apk) {
    $here = Split-Path -Parent $MyInvocation.MyCommand.Path
    $candidates = @(Get-ChildItem -Path $here -Filter 'Cadence*android*.apk' -ErrorAction SilentlyContinue)
    $downloads = Join-Path $env:USERPROFILE 'Downloads'
    $candidates += @(Get-ChildItem -Path $downloads -Filter 'Cadence*android*.apk' -ErrorAction SilentlyContinue)
    $pick = $candidates | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($pick) { $Apk = $pick.FullName }
}
if (-not $Apk -or -not (Test-Path $Apk)) { Fail 'No Cadence APK found. Put Cadence-x.y.z-android.apk next to this script or in Downloads, or pass -Apk <path>.' }
Say "Installing $Apk" 'DarkGray'

# ---- 3. Phone ------------------------------------------------------------------------
Step 'Connecting to your phone'
Adb start-server | Out-Null
if ($Wireless) {
    Say 'On the phone: Settings > System > Developer options > Wireless debugging > Pair device with pairing code.'
    $pairAddr = Read-Host 'Pairing IP address and port (e.g. 192.168.1.20:37099)'
    $code = Read-Host 'Six-digit pairing code'
    Say (Adb pair $pairAddr $code | Out-String)
    Say 'Now use the IP address and port shown under "Wireless debugging" (not the pairing one).'
    $conn = Read-Host 'IP address and port (e.g. 192.168.1.20:41235)'
    Say (Adb connect $conn | Out-String)
} else {
    Say 'Plug the phone in with a USB cable. If this is the first time:'
    Say '  1. Settings > About phone > tap "Build number" 7 times to unlock Developer options.'
    Say '  2. Settings > System > Developer options > turn on "USB debugging".'
    Say '  3. When the phone asks "Allow USB debugging?", tick "Always allow" and tap Allow.'
}

$deadline = (Get-Date).AddMinutes(3)
$serial = $null
$warned = $false
while (-not $serial) {
    $lines = (Adb devices) | Select-Object -Skip 1 | Where-Object { $_ -match '\S' }
    $ready = $lines | Where-Object { $_ -match '\tdevice$' }
    $unauth = $lines | Where-Object { $_ -match '\tunauthorized$' }
    if ($ready) { $serial = (($ready | Select-Object -First 1) -split '\t')[0]; break }
    if ($unauth -and -not $warned) { Say 'Phone found. Tap "Allow" on the USB debugging prompt on the phone...' 'Yellow'; $warned = $true }
    if ((Get-Date) -gt $deadline) { Fail 'No phone found after 3 minutes. Check the cable (data, not charge-only), USB debugging, and the Allow prompt.' }
    Start-Sleep -Seconds 2
}
$model = (Adb -s $serial shell getprop ro.product.model | Out-String).Trim()
Say "Connected: $model ($serial)" 'Green'

# ---- 4. Install ----------------------------------------------------------------------
Step 'Installing Cadence'
$out = Adb -s $serial install -r -d $Apk | Out-String
if ($out -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
    Say 'An older Cadence signed with a different key is installed. Removing it first (its saved presets on the phone will be lost)...' 'Yellow'
    Adb -s $serial uninstall $Package | Out-Null
    $out = Adb -s $serial install $Apk | Out-String
}
if ($out -notmatch 'Success') { Fail "Install failed:`n$out" }
Say 'Installed.' 'Green'

# ---- 5. Permissions ------------------------------------------------------------------
Step 'Setting up permissions'
# Sideloaded apps get "restricted settings" on Android 13+; allow them for Cadence.
Adb -s $serial shell appops set $Package ACCESS_RESTRICTED_SETTINGS allow | Out-Null

if (-not $SkipAccessibility) {
    $current = (Adb -s $serial shell settings get secure enabled_accessibility_services | Out-String).Trim()
    if ($current -eq 'null') { $current = '' }
    if ($current -notmatch [regex]::Escape($Service)) {
        $new = if ($current) { "$current`:$Service" } else { $Service }
        Adb -s $serial shell settings put secure enabled_accessibility_services "`"$new`"" | Out-Null
        Adb -s $serial shell settings put secure accessibility_enabled 1 | Out-Null
        Say 'Turned on Cadence in Accessibility (other services you had on are kept).' 'Green'
    } else {
        Say 'Cadence was already on in Accessibility.' 'DarkGray'
    }
}
# Keep long runs alive.
Adb -s $serial shell dumpsys deviceidle whitelist "+$Package" | Out-Null

# ---- 6. Open -------------------------------------------------------------------------
Adb -s $serial shell am start -n $Activity | Out-Null
Write-Host ''
Say "Done. Cadence is open on your $model." 'Green'
Say 'Next time, run this again with the new APK to update. Your presets are kept.' 'DarkGray'
Read-Host 'Press Enter to close'
