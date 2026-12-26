<#
.SYNOPSIS
  Publish README + LICENSE only to the Gitee mirror (D:\OPEN\DSP-GITEE).

.DESCRIPTION
  Gitee is used as a SHOWCASE + UPDATE manifest page, not a code mirror:
  README.md, LICENSE, RELEASE_NOTES.md and update.json are published there.
  The APK itself is hosted as a Gitee Release attachment (manual web upload;
  Gitee raw blocks anonymous access to large files). Full source lives on GitHub.

  Why such a narrow mirror:
  - Gitee review is slow for system-level audio code, and the repo is not meant
    to be a second source of truth;
  - GPL-3.0 only requires that recipients can obtain the source - one canonical
    repository (GitHub) is enough, as long as the README points to it.

  Transformations applied to the published README:
  - relative links whose target is NOT published on Gitee (PRIVACY_POLICY.md /
    THIRD-PARTY-NOTICES.md) are rewritten to absolute GitHub URLs;
    RELEASE_NOTES.md IS published, so its relative link is kept working;
  - a one-line banner is inserted under the title telling readers this is a
    showcase page and where the real source is.

.PARAMETER Version
  Optional label appended to the sync commit message (e.g. v0.4.2).

.PARAMETER DryRun
  Show what would be written without touching the Gitee mirror.

.PARAMETER NoPush
  Commit to the Gitee mirror but skip git push.

.PARAMETER ApkPath
  Optional local release APK used to compute sha256/size for update.json (not
  committed to the Gitee git repo). Upload the same APK to the Gitee Release
  page under tag V<versionName> with filename Sonicraft-<versionName>.apk.

.PARAMETER DownloadUrl
  Optional explicit APK download URL for update.json (overrides the default
  Gitee Release URL https://gitee.com/jiangjie977/Sonicraft-DSP/releases/download/<GiteeTag>/Sonicraft-<versionName>.apk).

.PARAMETER GiteeTag
  Optional Gitee Release tag (default: V<versionName>, e.g. V0.7.1).

.PARAMETER Note
  Optional release note for update.json; defaults to RELEASE_NOTES.md (trimmed).

.EXAMPLE
  .\tools\publish_gitee.ps1 -Version v0.4.2
#>
param(
    [string]$Version = "",
    [switch]$DryRun,
    [switch]$NoPush,
    [string]$ApkPath = "",
    [string]$DownloadUrl = "",
    [string]$GiteeTag = "",
    [string]$Note = ""
)

$ErrorActionPreference = "Stop"

# Extract the current version section from RELEASE_NOTES.md and convert to plain
# text for the in-app OTA dialog (no raw Markdown, no mid-sentence truncation).
# Keep this script pure ASCII: full-width brackets are built from code points.
function Convert-ReleaseNotesToPlain([string]$md, [string]$ver) {
    $lb = [char]0x3010
    $rb = [char]0x3011
    $lines = ($md -replace "`r`n", "`n").Split("`n")
    $prefix = "## v$ver"
    $start = -1
    for ($i = 0; $i -lt $lines.Length; $i++) {
        $t = $lines[$i].TrimStart()
        if ($t.StartsWith($prefix)) {
            $rest = $t.Substring($prefix.Length)
            if ($rest.Length -eq 0 -or (-not [char]::IsLetterOrDigit($rest[0]) -and $rest[0] -ne '.')) {
                $start = $i; break
            }
        }
    }
    if ($start -lt 0) { return "" }
    $end = $lines.Length
    for ($j = $start + 1; $j -lt $lines.Length; $j++) {
        if ($lines[$j].TrimStart().StartsWith("## v")) { $end = $j; break }
    }
    $out = New-Object System.Collections.Generic.List[string]
    for ($k = $start; $k -lt $end; $k++) {
        $t = $lines[$k].Trim()
        if ($t.StartsWith("## v") -and $out.Count -eq 0) {
            $clean = $t.Substring(3).Trim()
        } elseif ($t.StartsWith("### ")) {
            $clean = "$lb" + $t.Substring(4).Trim() + "$rb"
        } elseif ($t.StartsWith("> ")) {
            $clean = $t.Substring(2).Trim()
        } elseif ($t.StartsWith("# ")) {
            $clean = ""
        } elseif ($t.StartsWith("- ")) {
            $clean = "- " + $t.Substring(2).Trim()
        } elseif ($t.Length -eq 0) {
            $clean = ""
        } else {
            $clean = $t
        }
        $clean = $clean -replace '\*\*([^*]+)\*\*', '$1' -replace '`([^`]+)`', '$1' -replace '\[([^\]]+)\]\([^)]+\)', '$1'
        if ($clean.Length -eq 0 -and $out.Count -gt 0 -and $out[$out.Count - 1].Length -eq 0) { continue }
        $out.Add($clean)
    }
    return ($out -join "`n").Trim()
}

$src = "D:\OPEN\DSP"
$dst = "D:\OPEN\DSP-GITEE"
$gh = "https://github.com/jiangjie977/Sonicraft-DSP"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

if (-not (Test-Path $dst)) {
    if ($DryRun) { Write-Host "Dry run: would create $dst" } else { New-Item -ItemType Directory -Path $dst -Force | Out-Null }
}

# --- build README for Gitee ---------------------------------------------
$readme = [IO.File]::ReadAllText((Join-Path $src "README.md"), [Text.Encoding]::UTF8)

# 1) rewrite ONLY the links whose targets are absent on Gitee.
#    RELEASE_NOTES.md is published here, so its relative link is kept.
$readme = $readme -replace '\]\(PRIVACY_POLICY\.md\)', "]($gh/blob/main/PRIVACY_POLICY.md)"
$readme = $readme -replace '\]\(THIRD-PARTY-NOTICES\.md\)', "]($gh/blob/main/THIRD-PARTY-NOTICES.md)"

# 2) banner under the first heading (explains what this repo contains)
$banner = "> 本仓库为 **Gitee 展示页**，仅包含 README、LICENSE 与发行说明；" +
    "完整源码、隐私政策与问题跟踪见 [GitHub 仓库]($gh)。`r`n`r`n"
$readme = [regex]::Replace($readme, '^(#\s+Sonicraft\s*\r?\n)', "`$1`r`n$banner", 1)

if ($DryRun) {
    Write-Host "Dry run finished. Files would be written to $dst :"
    Write-Host "  - README.md (2 links rewritten, 1 banner inserted)"
    Write-Host "  - LICENSE"
    Write-Host "  - RELEASE_NOTES.md"
    if ($ApkPath) {
        Write-Host "  - update.json (sha256/size from $ApkPath; APK must be uploaded to Gitee Release manually)"
    } elseif (Test-Path (Join-Path $src "update.json")) {
        Write-Host "  - update.json"
    }
    exit 0
}

[IO.File]::WriteAllText((Join-Path $dst "README.md"), $readme, $utf8NoBom)
Copy-Item (Join-Path $src "LICENSE") (Join-Path $dst "LICENSE") -Force
Copy-Item (Join-Path $src "RELEASE_NOTES.md") (Join-Path $dst "RELEASE_NOTES.md") -Force
Write-Host "Wrote README.md + LICENSE + RELEASE_NOTES.md to $dst"

# --- OTA: update.json only (APK hosted on Gitee Release attachment) ------
# NOTE: Gitee raw returns 403 "large file require login" for large files, so the
# APK is NOT stored in this git mirror. Upload it manually on the Gitee Release
# page (tag V<versionName>, file Sonicraft-<versionName>.apk).
$giteeReleaseBase = "https://gitee.com/jiangjie977/Sonicraft-DSP/releases/download"
$manifestSrc = Join-Path $src "update.json"
if ($ApkPath) {
    if (-not (Test-Path -LiteralPath $ApkPath)) { throw "APK not found: $ApkPath" }
    $gradleText = [IO.File]::ReadAllText((Join-Path $src "app\build.gradle.kts"), [Text.Encoding]::UTF8)
    $mName = [regex]::Match($gradleText, 'versionName\s*=\s*"([^"]+)"')
    if (-not $mName.Success) { throw "Cannot read versionName from app/build.gradle.kts" }
    $verName = $mName.Groups[1].Value
    $tag = if ($GiteeTag) { $GiteeTag } else { "V$verName" }
    $apkName = "Sonicraft-$verName.apk"
    $dlUrl = if ($DownloadUrl) { $DownloadUrl } else { "$giteeReleaseBase/$tag/$apkName" }

    $noteText = $Note
    if (-not $noteText) {
        $rn = Join-Path $src "RELEASE_NOTES.md"
        if (Test-Path $rn) {
            $md = [IO.File]::ReadAllText($rn, [Text.Encoding]::UTF8)
            $noteText = Convert-ReleaseNotesToPlain -md $md -ver $verName
        }
    }
    & (Join-Path $src "tools\update_manifest.ps1") -ApkPath $ApkPath -DownloadUrl $dlUrl -OutFile $manifestSrc -Note $noteText -RepoRoot $src
    if (-not (Test-Path -LiteralPath $manifestSrc)) { throw "update_manifest.ps1 did not produce $manifestSrc" }
    Copy-Item -LiteralPath $manifestSrc -Destination (Join-Path $dst "update.json") -Force
    Write-Host "Wrote update.json to $dst (apk url: $dlUrl)"
    Write-Host "Reminder: upload $apkName to Gitee Release tag $tag (https://gitee.com/jiangjie977/Sonicraft-DSP/releases) so the url is downloadable."
} elseif (Test-Path -LiteralPath $manifestSrc) {
    Copy-Item -LiteralPath $manifestSrc -Destination (Join-Path $dst "update.json") -Force
    Write-Host "Wrote update.json to $dst (no -ApkPath; APK not updated)"
} else {
    Write-Warning "No $manifestSrc and no -ApkPath; update.json not published"
}

# --- commit + push -------------------------------------------------------
Push-Location $dst
if (-not (Test-Path (Join-Path $dst ".git"))) {
    git init -q
    # Gitee 新建仓库的默认分支是 master（不是 main）——用 master 可避免首页空白
    git branch -M master
    Write-Host "Initialized empty Gitee mirror at $dst (branch: master)"
}

git add -A
$staged = git status --porcelain
if (-not $staged) {
    Write-Host "Nothing to publish - Gitee mirror already up to date."
    Pop-Location
    exit 0
}

$srcCommit = (git -C $src log -1 --format="%h")
$label = if ($Version) { " ($Version)" } else { "" }
git commit -m "docs: sync README/LICENSE from GitHub$label [src $srcCommit]"
if ($LASTEXITCODE -ne 0) {
    Write-Error "git commit failed"
    Pop-Location
    exit 1
}

if ($NoPush) {
    Write-Host "Committed locally (NoPush). Configure remote then: git push -u origin HEAD"
    Pop-Location
    exit 0
}

git push -u origin HEAD
$code = $LASTEXITCODE
if ($code -ne 0) {
    Write-Error "git push failed with exit code $code (use -NoPush if the Gitee remote is not configured yet)"
}
Pop-Location
exit $code
