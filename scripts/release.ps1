# IMusic 发版脚本
#
# 一条命令完成：建 tag → 推 tag → 建 GitHub Release → 建 Gitee Release → 上传 APK → 校验直链
#
# 用法：
#   .\scripts\release.ps1 -Version 1.0.6 -VersionCode 7
#   .\scripts\release.ps1 -Version 1.0.6 -VersionCode 7 -Changelog "修复若干问题"
#
# 前置条件：
#   1. app/build.gradle.kts 里 versionName / versionCode 已改成目标值
#   2. IMusic-<Version>.apk 已放在仓库根目录
#   3. 根目录 update.json 已更新（versionCode / versionName / sha256 / size）
#   4. GITEE_TOKEN 环境变量或 .local/release-credentials.json 里有令牌
#   5. gh 已登录 GitHub

param(
    [Parameter(Mandatory = $true)][string]$Version,
    [Parameter(Mandatory = $true)][int]$VersionCode,
    [string]$Changelog = ''
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$tag = "v$Version"
$apkName = "IMusic-$Version.apk"
$apkPath = Join-Path $root $apkName
$ghRepo = 'Ianzhyh/IMusic'
$giteeOwner = 'Ianzhyh'
$giteeRepo = 'IMusic'

function Fail($msg) { Write-Host "❌ $msg" -ForegroundColor Red; exit 1 }
function Ok($msg) { Write-Host "✅ $msg" -ForegroundColor Green }
function Step($msg) { Write-Host "`n=== $msg ===" -ForegroundColor Cyan }

# ---------- 取令牌 ----------
function Get-GiteeToken {
    $t = [Environment]::GetEnvironmentVariable('GITEE_TOKEN', 'User')
    if (-not $t) { $t = [Environment]::GetEnvironmentVariable('GITEE_TOKEN', 'Process') }
    if (-not $t) {
        $cfg = Join-Path $root '.local\release-credentials.json'
        if (Test-Path $cfg) { $t = (Get-Content $cfg -Raw | ConvertFrom-Json).gitee_token }
    }
    if (-not $t) { Fail "找不到 Gitee 令牌。请设置用户环境变量 GITEE_TOKEN，或创建 .local\release-credentials.json" }
    return $t
}

$token = Get-GiteeToken

# ---------- 前置校验 ----------
Step "前置校验"

if (-not (Test-Path $apkPath)) { Fail "APK 不存在：$apkPath" }
$apkSize = (Get-Item $apkPath).Length
$apkHash = (Get-FileHash $apkPath -Algorithm SHA256).Hash.ToLower()
Ok "APK: $apkName ($([math]::Round($apkSize/1MB,1)) MB)"

# 版本号一致性
$gradle = Get-Content 'app\build.gradle.kts' -Raw
if ($gradle -notmatch "versionName\s*=\s*`"$([regex]::Escape($Version))`"") {
    Fail "app/build.gradle.kts 的 versionName 不是 $Version"
}
if ($gradle -notmatch "versionCode\s*=\s*$VersionCode\b") {
    Fail "app/build.gradle.kts 的 versionCode 不是 $VersionCode"
}
Ok "gradle 版本号一致：$Version / $VersionCode"

# update.json 一致性（这是客户端校验的依据，必须完全对上）
if (-not (Test-Path 'update.json')) { Fail "根目录缺 update.json" }
$manifest = Get-Content 'update.json' -Raw | ConvertFrom-Json
if ($manifest.versionCode -ne $VersionCode) { Fail "update.json versionCode=$($manifest.versionCode)，应为 $VersionCode" }
if ($manifest.versionName -ne $Version) { Fail "update.json versionName=$($manifest.versionName)，应为 $Version" }
if ($manifest.sha256 -ne $apkHash) { Fail "update.json sha256 与 APK 实际不符`n  清单: $($manifest.sha256)`n  实际: $apkHash" }
if ([long]$manifest.size -ne $apkSize) { Fail "update.json size=$($manifest.size)，实际 $apkSize" }
if ($manifest.downloadUrl -notmatch "/download/$tag/") { Fail "update.json downloadUrl 里的 tag 不是 $tag" }
Ok "update.json 与 APK 完全一致（sha256 / size / 版本号）"

# 工作区干净
if ((git status --porcelain)) { Fail "工作区有未提交改动，先提交" }
Ok "工作区干净"

# ---------- tag ----------
Step "创建并推送 tag $tag"

$existing = git tag -l $tag
if ($existing) {
    Write-Host "  tag $tag 已存在，跳过创建"
} else {
    $notes = if ($Changelog) { $Changelog } else { "IMusic $tag" }
    git tag -a $tag -m $notes
    Ok "tag 已创建"
}

foreach ($remote in @('github', 'gitee')) {
    $remoteTag = git ls-remote --tags $remote "refs/tags/$tag" 2>$null
    if ($remoteTag) {
        Write-Host "  $remote 已有 $tag，跳过"
    } else {
        git push $remote $tag 2>&1 | Out-Null
        Ok "已推送到 $remote"
    }
}

# ---------- GitHub Release ----------
Step "GitHub Release"

$ghExists = & gh release view $tag --repo $ghRepo --json tagName 2>$null
if ($ghExists) {
    Write-Host "  GitHub Release $tag 已存在，跳过"
} else {
    $notesFile = Join-Path $env:TEMP "rel_notes_$Version.md"
    $body = if ($manifest.changelog) { $manifest.changelog } else { $Changelog }
    Set-Content -Path $notesFile -Value "## IMusic $tag`n`n$body`n`n---`n**SHA-256**：``$apkHash``" -Encoding UTF8
    & gh release create $tag $apkPath --repo $ghRepo --title "IMusic $tag" --notes-file $notesFile 2>&1 | Out-Null
    Remove-Item $notesFile -ErrorAction SilentlyContinue
    Ok "GitHub Release 已创建"
}

# ---------- Gitee Release ----------
Step "Gitee Release"

$apiBase = "https://gitee.com/api/v5/repos/$giteeOwner/$giteeRepo"

# 查是否已有该 tag 的 release
$relId = $null
try {
    $list = Invoke-RestMethod -Uri "$apiBase/releases?access_token=$token&per_page=100" -TimeoutSec 60
    $hit = $list | Where-Object { $_.tag_name -eq $tag } | Select-Object -First 1
    if ($hit) { $relId = $hit.id; Write-Host "  Gitee Release $tag 已存在（id=$relId）" }
} catch {
    Fail "查询 Gitee Release 失败：$($_.Exception.Message)"
}

if (-not $relId) {
    $body = @{
        access_token     = $token
        tag_name         = $tag
        name             = "IMusic $tag"
        body             = $manifest.changelog
        prerelease       = $false
        target_commitish = 'master'
    }
    try {
        $rel = Invoke-RestMethod -Uri "$apiBase/releases" -Method Post -Body $body -TimeoutSec 60
        $relId = $rel.id
        Ok "Gitee Release 已创建（id=$relId）"
    } catch {
        Fail "创建 Gitee Release 失败：$($_.Exception.Message) $($_.ErrorDetails.Message)"
    }
}

# 检查附件是否已存在，避免重复上传
$needUpload = $true
try {
    $attached = Invoke-RestMethod -Uri "$apiBase/releases/$relId/attach_files?access_token=$token" -TimeoutSec 60
    if ($attached | Where-Object { $_.name -eq $apkName }) {
        Write-Host "  附件 $apkName 已存在，跳过上传"
        $needUpload = $false
    }
} catch { }

if ($needUpload) {
    Write-Host "  上传 $apkName ..."
    Add-Type -AssemblyName System.Net.Http
    $client = New-Object System.Net.Http.HttpClient
    $client.Timeout = [TimeSpan]::FromMinutes(15)
    $content = New-Object System.Net.Http.MultipartFormDataContent
    $fs = [System.IO.File]::OpenRead($apkPath)
    $fc = New-Object System.Net.Http.StreamContent($fs)
    $fc.Headers.ContentType = [System.Net.Http.Headers.MediaTypeHeaderValue]::Parse('application/vnd.android.package-archive')
    $content.Add($fc, 'file', $apkName)
    # 令牌必须走 query，放 form 里会 401
    $url = "$apiBase/releases/$relId/attach_files?access_token=$token"
    try {
        $resp = $client.PostAsync($url, $content).Result
        if (-not $resp.IsSuccessStatusCode) {
            Fail "上传失败 HTTP $([int]$resp.StatusCode): $($resp.Content.ReadAsStringAsync().Result)"
        }
        Ok "附件上传成功"
    } finally {
        $fs.Close(); $content.Dispose(); $client.Dispose()
    }
}

# ---------- 直链校验 ----------
Step "直链校验（模拟旧客户端下载）"

$dl = $manifest.downloadUrl
$resp = Invoke-WebRequest -Uri $dl -Method Head -TimeoutSec 60 -UseBasicParsing
if ($resp.StatusCode -ne 200) { Fail "直链返回 HTTP $($resp.StatusCode)" }
$len = [long]$resp.Headers['Content-Length']
if ($len -ne $apkSize) { Fail "直链 Content-Length=$len，应为 $apkSize" }
Ok "直链可用：HTTP 200 / $len bytes"

# ---------- 完成 ----------
Step "完成"

Write-Host "GitHub : https://github.com/$ghRepo/releases/tag/$tag" -ForegroundColor Green
Write-Host "Gitee  : https://gitee.com/$giteeOwner/$giteeRepo/releases/tag/$tag" -ForegroundColor Green
Write-Host "下载   : $dl" -ForegroundColor Green
Write-Host ""
Write-Host "旧客户端点击「检查更新」→ 读 update.json → 比对 versionCode($VersionCode) → 下载 → SHA-256 校验 → 安装" -ForegroundColor DarkGray
