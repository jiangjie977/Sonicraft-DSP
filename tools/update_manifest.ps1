<#
.SYNOPSIS
  Generate update.json for the in-app OTA updater.

.DESCRIPTION
  Reads versionCode / versionName from app/build.gradle.kts, requires an APK path,
  computes size + SHA-256, and writes a UTF-8 (no BOM) JSON manifest:
    { versionCode, versionName, url, sha256, size, note }

  The APK is hosted as a Gitee Release attachment named
  Sonicraft-<versionName>.apk; when -DownloadUrl is omitted the Gitee Release
  URL for tag V<versionName> is used (requires uploading the APK on the Gitee
  Release page; Gitee raw git blocks anonymous large-file access).
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$ApkPath,
    [string]$DownloadUrl = "",
    [string]$OutFile = "",
    [string]$Note = "",
    [string]$RepoRoot = "",
    [string]$GiteeTag = "",
    [string]$GiteeReleaseBaseUrl = "https://gitee.com/jiangjie977/Sonicraft-DSP/releases/download"
)

$ErrorActionPreference = "Stop"

if (-not $RepoRoot) {
    $RepoRoot = Split-Path -Parent $PSScriptRoot
}
if (-not $OutFile) {
    $OutFile = Join-Path $RepoRoot "update.json"
}

$gradlePath = Join-Path $RepoRoot "app\build.gradle.kts"
$gradleText = [IO.File]::ReadAllText($gradlePath, [Text.Encoding]::UTF8)
$mCode = [regex]::Match($gradleText, 'versionCode\s*=\s*(\d+)')
$mName = [regex]::Match($gradleText, 'versionName\s*=\s*"([^"]+)"')
if (-not $mCode.Success -or -not $mName.Success) {
    throw "Cannot read versionCode/versionName from $gradlePath"
}
$versionCode = [int]$mCode.Groups[1].Value
$versionName = $mName.Groups[1].Value

$apkItem = Get-Item -LiteralPath $ApkPath
if ($apkItem.Length -le 0) {
    throw "APK is empty: $ApkPath"
}
$sha256 = (Get-FileHash -LiteralPath $apkItem.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
$size = $apkItem.Length

if (-not $DownloadUrl) {
    $tag = if ($GiteeTag) { $GiteeTag } else { "V$versionName" }
    $DownloadUrl = "$GiteeReleaseBaseUrl/$tag/Sonicraft-$versionName.apk"
}
if ($DownloadUrl -notmatch '^https://') {
    throw "DownloadUrl must be https://"
}

function Escape-JsonString([string]$s) {
    if ($null -eq $s) { return "" }
    return $s.Replace('\', '\\').Replace('"', '\"').Replace("`r", '\r').Replace("`n", '\n').Replace("`t", '\t')
}

$json = @"
{
  "versionCode": $versionCode,
  "versionName": "$(Escape-JsonString $versionName)",
  "url": "$(Escape-JsonString $DownloadUrl)",
  "sha256": "$sha256",
  "size": $size,
  "note": "$(Escape-JsonString $Note)"
}
"@

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$outDir = Split-Path -Parent $OutFile
if ($outDir -and -not (Test-Path $outDir)) {
    New-Item -ItemType Directory -Path $outDir -Force | Out-Null
}
[IO.File]::WriteAllText($OutFile, $json + "`n", $utf8NoBom)
Write-Host "Wrote $OutFile (versionCode=$versionCode versionName=$versionName size=$size sha256=$sha256 url=$DownloadUrl)"
