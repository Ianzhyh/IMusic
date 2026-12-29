<#
.SYNOPSIS
    IMusic 一键测试、打包、更新清单、发布 Gitee & GitHub Releases 并校验直链的全自动脚本。
.DESCRIPTION
    直接双击仓库根目录的 release.bat 即可交互运行，也支持命令行传参无人值守执行：
      .\release.bat -Version 1.0.8 -VersionCode 9 -NotesFile notes.txt -AutoYes
      .\release.bat -BuildOnly          # 仅本地打包 + 生成 IMusic-<ver>.apk（不提交不发版）
      .\release.bat -SkipGiteeUpload    # 全流程发版，但跳过 Gitee APK 上传（先发 GitHub，稍后补传 Gitee）
      .\release.bat -GiteeOnly          # 仅补传当前版本 APK 到 Gitee Release 并校验直链
      .\release.bat -SkipTests          # 跳过单元测试（不推荐，仅紧急修包时用）
#>
param(
    [string]$Version = "",
    [int]$VersionCode = 0,
    [string]$Changelog = "",
    [string]$NotesFile = "",
    [switch]$SkipTests,
    [switch]$BuildOnly,
    [switch]$PublishOnly,
    [switch]$SkipGiteeUpload,
    [switch]$GiteeOnly,
    [switch]$AutoYes,
    [switch]$SkipPush,
    [switch]$SkipRelease,
    [string]$JdkHome = "D:\Android\jbr",
    [string]$AdbPath = "D:\android-sdk\platform-tools\adb.exe"
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)

$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
Set-Location $RepoRoot

function Write-Step([string]$Msg) {
    Write-Host ""
    Write-Host "============================================================" -ForegroundColor Cyan
    Write-Host "  $Msg" -ForegroundColor Cyan
    Write-Host "============================================================" -ForegroundColor Cyan
}

function Write-Ok([string]$Msg)   { Write-Host "[OK] $Msg" -ForegroundColor Green }
function Write-Warn([string]$Msg) { Write-Host "[WARN] $Msg" -ForegroundColor Yellow }
function Write-Err([string]$Msg)  { Write-Host "[ERR] $Msg" -ForegroundColor Red }

function Invoke-Native([string]$FilePath, [string[]]$ArgumentList, [switch]$AllowNonZero) {
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & $FilePath @ArgumentList
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevPref
    }
    if (-not $AllowNonZero -and $code -ne 0) {
        throw "命令执行失败 (退出码 $code): $FilePath $($ArgumentList -join ' ')"
    }
    return $code
}

function Ensure-Jdk21 {
    $candidates = @(
        $JdkHome,
        $env:JAVA_HOME,
        "D:\Android\jbr",
        "C:\Program Files\Android\Android Studio\jbr"
    ) | Where-Object { $_ -and (Test-Path (Join-Path $_ "bin\java.exe")) }

    if ($candidates.Count -eq 0) {
        throw "未找到 JDK 21（默认查找 D:\Android\jbr），请通过 -JdkHome 指定有效路径。"
    }
    $chosen = $candidates[0]
    $env:JAVA_HOME = $chosen
    $env:PATH = "$(Join-Path $chosen 'bin');$env:PATH"
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $verOut = (& java -version 2>&1 | Select-Object -First 1) -join ""
    $ErrorActionPreference = $prevPref
    Write-Ok "JAVA_HOME=$chosen ($verOut)"
}

function Get-CurrentVersion {
    $gradlePath = Join-Path $RepoRoot "app\build.gradle.kts"
    $content = Get-Content -Path $gradlePath -Raw -Encoding UTF8
    $codeMatch = [regex]::Match($content, 'versionCode\s*=\s*(\d+)')
    $nameMatch = [regex]::Match($content, 'versionName\s*=\s*"([^"]+)"')
    if (-not $codeMatch.Success -or -not $nameMatch.Success) {
        throw "无法从 app/build.gradle.kts 解析 versionCode / versionName"
    }
    return [PSCustomObject]@{
        VersionCode = [int]$codeMatch.Groups[1].Value
        VersionName = $nameMatch.Groups[1].Value
    }
}

function Get-NextPatchVersion([string]$Current) {
    $parts = $Current.Split('.')
    if ($parts.Count -ge 3 -and ($parts[2] -match '^\d+$')) {
        $parts[2] = ([int]$parts[2] + 1).ToString()
        return ($parts -join '.')
    }
    return "$Current.1"
}

function Set-GradleVersion([int]$NewCode, [string]$NewName) {
    $gradlePath = Join-Path $RepoRoot "app\build.gradle.kts"
    $content = Get-Content -Path $gradlePath -Raw -Encoding UTF8
    $updated = [regex]::Replace($content, 'versionCode\s*=\s*\d+', "versionCode = $NewCode", 1)
    $updated = [regex]::Replace($updated, 'versionName\s*=\s*"[^"]+"', "versionName = `"$NewName`"", 1)
    [System.IO.File]::WriteAllText($gradlePath, $updated, [System.Text.UTF8Encoding]::new($false))
    Write-Ok "已更新 app/build.gradle.kts -> versionName=$NewName, versionCode=$NewCode"
}

function Update-ReadmeBadges([string]$NewName, [int]$PassingTests) {
    $readmePath = Join-Path $RepoRoot "README.md"
    if (-not (Test-Path $readmePath)) { return }
    $content = Get-Content -Path $readmePath -Raw -Encoding UTF8
    $updated = [regex]::Replace($content, 'release-v[0-9A-Za-z._-]+-success', "release-v$NewName-success")
    $updated = [regex]::Replace($updated, '/releases/tag/v[0-9A-Za-z._-]+', "/releases/tag/v$NewName")
    if ($PassingTests -gt 0) {
        $updated = [regex]::Replace($updated, 'tests-\d+%20passing-brightgreen', "tests-$PassingTests%20passing-brightgreen")
    }
    [System.IO.File]::WriteAllText($readmePath, $updated, [System.Text.UTF8Encoding]::new($false))
    Write-Ok "已同步 README.md 版本徽章 -> v$NewName"
}

function Test-StringsParity {
    $zhXml = [xml](Get-Content -Encoding UTF8 (Join-Path $RepoRoot "app\src\main\res\values\strings.xml"))
    $enXml = [xml](Get-Content -Encoding UTF8 (Join-Path $RepoRoot "app\src\main\res\values-en\strings.xml"))
    $zhKeys = $zhXml.resources.string | ForEach-Object { $_.name }
    $enKeys = $enXml.resources.string | ForEach-Object { $_.name }
    $onlyZh = @($zhKeys | Where-Object { $enKeys -notcontains $_ })
    $onlyEn = @($enKeys | Where-Object { $zhKeys -notcontains $_ })
    if ($onlyZh.Count -gt 0 -or $onlyEn.Count -gt 0) {
        Write-Err "中英文 strings.xml 键不一致！onlyZh=$($onlyZh -join ', ') | onlyEn=$($onlyEn -join ', ')"
        throw "strings.xml 校验未通过"
    }
    Write-Ok "中英文 strings.xml 校验通过（各 $($zhKeys.Count) 条，0 缺失）"
}

function Get-GiteeCredentials {
    $owner = "Ianzhyh"
    $repo  = "IMusic"
    $token = [Environment]::GetEnvironmentVariable("GITEE_TOKEN", "User")
    if (-not $token) { $token = [Environment]::GetEnvironmentVariable("GITEE_TOKEN", "Process") }
    $credPath = Join-Path $RepoRoot ".local\release-credentials.json"
    if (Test-Path $credPath) {
        $cred = Get-Content -Path $credPath -Raw -Encoding UTF8 | ConvertFrom-Json
        if ($cred.gitee_owner) { $owner = $cred.gitee_owner }
        if ($cred.gitee_repo)  { $repo  = $cred.gitee_repo }
        if (-not $token -and $cred.gitee_token) { $token = $cred.gitee_token }
    }
    return [PSCustomObject]@{
        Owner = $owner
        Repo  = $repo
        Token = $token
    }
}

function Publish-GiteeRelease([string]$Tag, [string]$Title, [string]$Body, [string]$ApkPath, [long]$ExpectedSize, [switch]$SkipUpload) {
    $cred = Get-GiteeCredentials
    if (-not $cred.Token) {
        Write-Warn "未找到 Gitee 令牌（环境变量 GITEE_TOKEN 或 .local\release-credentials.json），跳过 Gitee Release。"
        return $null
    }
    $owner = $cred.Owner
    $repo  = $cred.Repo
    $token = $cred.Token
    $apiBase = "https://gitee.com/api/v5/repos/$owner/$repo"
    $fileName = [System.IO.Path]::GetFileName($ApkPath)
    $relId = $null

    # 查询是否已存在该 tag 的 Release
    $list = Invoke-RestMethod -Uri "$apiBase/releases?access_token=$token&per_page=100" -TimeoutSec 60
    $hit = @($list) | Where-Object { $_.tag_name -eq $Tag } | Select-Object -First 1
    if ($hit) {
        $relId = $hit.id
        Write-Warn "Gitee 已存在 Release $Tag (id=$relId)，更新说明..."
        $patchPayload = @{
            access_token = $token
            tag_name     = $Tag
            name         = $Title
            body         = $Body
            prerelease   = $false
        } | ConvertTo-Json -Depth 4
        $patchBytes = [System.Text.Encoding]::UTF8.GetBytes($patchPayload)
        Invoke-RestMethod -Uri "$apiBase/releases/$relId" -Method Patch -ContentType "application/json; charset=utf-8" -Body $patchBytes -TimeoutSec 60 | Out-Null
    } else {
        $createPayload = @{
            access_token     = $token
            tag_name         = $Tag
            name             = $Title
            body             = $Body
            prerelease       = $false
            target_commitish = "master"
        } | ConvertTo-Json -Depth 4
        $createBytes = [System.Text.Encoding]::UTF8.GetBytes($createPayload)
        $created = Invoke-RestMethod -Uri "$apiBase/releases" -Method Post -ContentType "application/json; charset=utf-8" -Body $createBytes -TimeoutSec 60
        $relId = $created.id
        Write-Ok "已创建 Gitee Release $Tag (id=$relId)"
    }

    $releasePage = "https://gitee.com/$owner/$repo/releases/tag/$Tag"
    if ($SkipUpload) {
        Write-Warn "已按 -SkipGiteeUpload 跳过 Gitee APK 上传（客户端将自动回退 GitHub APK）；稍后可运行 release.bat -GiteeOnly 补传，或手动上传至: $releasePage"
        return $releasePage
    }

    # 若存在同名旧附件则先删除，确保重新发版也能更新为新包
    try {
        $attached = Invoke-RestMethod -Uri "$apiBase/releases/$relId/attach_files?access_token=$token" -TimeoutSec 60
        foreach ($att in @($attached)) {
            if ($att.name -eq $fileName) {
                Invoke-RestMethod -Uri "$apiBase/releases/$relId/attach_files/$($att.id)?access_token=$token" -Method Delete -TimeoutSec 60 | Out-Null
                Write-Warn "已删除 Gitee 旧同名附件 $fileName (id=$($att.id))"
            }
        }
    } catch { }

    # Gitee 附件上传令牌必须走 query string（放 form 里会 401）；关闭 Expect: 100-continue 与 HTTP/2 防止代理/网关卡死
    Write-Host "  正在上传 $fileName 至 Gitee Release ..." -ForegroundColor Gray
    $uploadUrl = "$apiBase/releases/$relId/attach_files?access_token=$token"
    $prevPref = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    $curlOut = & curl.exe --http1.1 --noproxy "*" -H "Expect:" -sS --max-time 600 -w "`nHTTP_STATUS:%{http_code}" -X POST $uploadUrl -F "file=@$ApkPath;type=application/vnd.android.package-archive" 2>&1
    $curlExit = $LASTEXITCODE
    $ErrorActionPreference = $prevPref
    $curlText = ($curlOut -join "`n")
    $statusMatch = [regex]::Match($curlText, 'HTTP_STATUS:(\d+)')
    $httpCode = if ($statusMatch.Success) { [int]$statusMatch.Groups[1].Value } else { 0 }
    if ($curlExit -ne 0 -or $httpCode -lt 200 -or $httpCode -ge 300) {
        throw "Gitee 附件上传失败 (curl=$curlExit, HTTP $httpCode): $curlText"
    }
    Write-Ok "Gitee 附件上传成功 (HTTP $httpCode)"

    # 模拟客户端应用内更新做直链 HEAD 校验（允许跟随 CDN 重定向）
    $directUrl = "https://gitee.com/$owner/$repo/releases/download/$Tag/$fileName"
    $headResp = Invoke-WebRequest -Uri $directUrl -Method Head -TimeoutSec 60 -UseBasicParsing
    if ($headResp.StatusCode -ne 200) {
        throw "Gitee 直链返回 HTTP $($headResp.StatusCode): $directUrl"
    }
    $remoteLen = [long]$headResp.Headers["Content-Length"]
    if ($remoteLen -ne $ExpectedSize) {
        throw "Gitee 直链字节数不符：远端=$remoteLen，本地=$ExpectedSize"
    }
    Write-Ok "Gitee 直链校验通过：HTTP 200 / $remoteLen bytes"
    return $releasePage
}

function Publish-GitHubRelease([string]$Tag, [string]$Title, [string]$Body, [string]$ApkPath) {
    $ghCmd = Get-Command gh -ErrorAction SilentlyContinue
    if (-not $ghCmd) {
        Write-Warn "未检测到 gh CLI，跳过 GitHub Release 上传。"
        return $null
    }
    $notesTmp = Join-Path $env:TEMP "imusic_gh_notes_$Tag.md"
    [System.IO.File]::WriteAllText($notesTmp, $Body, [System.Text.UTF8Encoding]::new($false))
    try {
        $prevPref = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        & gh release view $Tag --repo Ianzhyh/IMusic *> $null
        $exists = ($LASTEXITCODE -eq 0)
        $ErrorActionPreference = $prevPref

        if ($exists) {
            Write-Warn "GitHub 已存在 Release $Tag，更新说明并覆盖附件..."
            Invoke-Native "gh" @("release", "edit", $Tag, "--repo", "Ianzhyh/IMusic", "--title", $Title, "--notes-file", $notesTmp) | Out-Null
            Invoke-Native "gh" @("release", "upload", $Tag, $ApkPath, "--repo", "Ianzhyh/IMusic", "--clobber") | Out-Null
        } else {
            Invoke-Native "gh" @("release", "create", $Tag, $ApkPath, "--repo", "Ianzhyh/IMusic", "--title", $Title, "--notes-file", $notesTmp) | Out-Null
        }
        $ghUrl = "https://github.com/Ianzhyh/IMusic/releases/tag/$Tag"
        Write-Ok "已发布 GitHub Release: $ghUrl"
        return $ghUrl
    } finally {
        Remove-Item $notesTmp -Force -ErrorAction SilentlyContinue
    }
}

# ==============================================================================
# 主流程
# ==============================================================================
Write-Step "1/7 环境与版本检查"
Ensure-Jdk21
$cur = Get-CurrentVersion
$suggestedVer = Get-NextPatchVersion $cur.VersionName
$suggestedCode = $cur.VersionCode + 1
Write-Host "当前版本: v$($cur.VersionName) (versionCode = $($cur.VersionCode))" -ForegroundColor White

if ($GiteeOnly) {
    $PublishOnly = $true
    if (-not $Version) { $Version = $cur.VersionName }
    if ($VersionCode -le 0) { $VersionCode = $cur.VersionCode }
}

if (-not $Version) {
    if ($AutoYes) {
        $Version = $suggestedVer
    } else {
        $inputVer = Read-Host "请输入新版本号 [直接回车使用 $suggestedVer，输入 same 保持 $($cur.VersionName)]"
        if ([string]::IsNullOrWhiteSpace($inputVer)) {
            $Version = $suggestedVer
        } elseif ($inputVer.Trim().ToLower() -eq "same") {
            $Version = $cur.VersionName
            if ($VersionCode -le 0) { $VersionCode = $cur.VersionCode }
        } else {
            $Version = $inputVer.Trim().TrimStart('v', 'V')
        }
    }
} else {
    $Version = $Version.Trim().TrimStart('v', 'V')
}

if ($VersionCode -le 0) {
    if ($Version -eq $cur.VersionName -and -not $AutoYes) {
        $inputCode = Read-Host "请输入 versionCode [直接回车使用 $($cur.VersionCode)]"
        $VersionCode = if ([string]::IsNullOrWhiteSpace($inputCode)) { $cur.VersionCode } else { [int]$inputCode.Trim() }
    } elseif ($Version -eq $cur.VersionName) {
        $VersionCode = $cur.VersionCode
    } else {
        if ($AutoYes) {
            $VersionCode = $suggestedCode
        } else {
            $inputCode = Read-Host "请输入 versionCode [直接回车使用 $suggestedCode]"
            $VersionCode = if ([string]::IsNullOrWhiteSpace($inputCode)) { $suggestedCode } else { [int]$inputCode.Trim() }
        }
    }
}

$Tag = "v$Version"
$ApkName = "IMusic-$Version.apk"
Write-Ok "目标版本: $Tag (versionCode = $VersionCode) | 产物: $ApkName"

# 收集更新说明
if ($NotesFile -and (Test-Path $NotesFile)) {
    $Changelog = (Get-Content -Path $NotesFile -Raw -Encoding UTF8).Trim()
}
if (-not $Changelog -and -not $BuildOnly) {
    if ($AutoYes) {
        $recent = (& git log -n 5 --pretty=format:"• %s") -join "`n"
        $Changelog = "版本 $Tag 更新`n`n$recent"
    } else {
        Write-Host ""
        Write-Host "更新日志选项：" -ForegroundColor White
        Write-Host "  1) 直接输入一行更新摘要并回车"
        Write-Host "  2) 输入 edit 打开记事本编写多行更新日志（保存并关闭记事本后继续）"
        Write-Host "  3) 直接回车自动按最近 git 提交生成"
        $noteInput = Read-Host "更新日志"
        if ($noteInput -eq "edit") {
            $tmpNote = Join-Path $env:TEMP "imusic_changelog_$Version.txt"
            [System.IO.File]::WriteAllText($tmpNote, "本次 v$Version 更新：`r`n`r`n• ", [System.Text.UTF8Encoding]::new($true))
            Start-Process notepad.exe -ArgumentList "`"$tmpNote`"" -Wait
            $Changelog = (Get-Content -Path $tmpNote -Raw -Encoding UTF8).Trim()
            Remove-Item $tmpNote -Force -ErrorAction SilentlyContinue
        } elseif (-not [string]::IsNullOrWhiteSpace($noteInput)) {
            $Changelog = $noteInput.Trim()
        } else {
            $recent = (& git log -n 5 --pretty=format:"• %s") -join "`n"
            $Changelog = "版本 $Tag 更新`n`n$recent"
        }
    }
}

if (-not $AutoYes -and -not $BuildOnly -and -not $PublishOnly) {
    Write-Host ""
    $modeChoice = Read-Host "执行模式：[1] 完整测试+打包+提交+双平台发版(默认)  [2] 仅本地打包APK  [3] 完整发版但跳过Gitee传包(先发GitHub)"
    if ($modeChoice.Trim() -eq "2") { $BuildOnly = $true }
    if ($modeChoice.Trim() -eq "3") { $SkipGiteeUpload = $true }
}

if ($PublishOnly) {
    $SkipPush = $true
    $outApk = Join-Path $RepoRoot $ApkName
    if (-not (Test-Path $outApk)) {
        throw "-PublishOnly 模式未找到已有发布包: $outApk"
    }
    $apkInfo = Get-Item $outApk
    $sha256 = (Get-FileHash -Path $outApk -Algorithm SHA256).Hash.ToLowerInvariant()
    $sizeMB = [Math]::Round($apkInfo.Length / 1MB, 2)
    $downloadUrl = "https://gitee.com/Ianzhyh/IMusic/releases/download/$Tag/$ApkName"
    $githubDownloadUrl = "https://github.com/Ianzhyh/IMusic/releases/download/$Tag/$ApkName"
    if (-not $Changelog -and (Test-Path (Join-Path $RepoRoot "update.json"))) {
        $Changelog = (Get-Content (Join-Path $RepoRoot "update.json") -Raw -Encoding UTF8 | ConvertFrom-Json).changelog
    }
    Write-Ok "复用已有发布包 $ApkName ($sizeMB MB) / SHA-256: $sha256"
} else {
Write-Step "2/7 校验资源与写入版本号"
Test-StringsParity
if ($VersionCode -ne $cur.VersionCode -or $Version -ne $cur.VersionName) {
    Set-GradleVersion -NewCode $VersionCode -NewName $Version
}

Write-Step "3/7 运行 Gradle 测试与 Release 签名构建"
$gradleTasks = @()
if (-not $SkipTests) {
    $gradleTasks += ":app:testDebugUnitTest"
}
$gradleTasks += ":app:assembleRelease"
$gradleArgs = $gradleTasks + @("--max-workers=2", "--console=plain")
Write-Host "执行: .\gradlew.bat $($gradleArgs -join ' ')" -ForegroundColor Gray
Invoke-Native (Join-Path $RepoRoot "gradlew.bat") $gradleArgs | Out-Null

$passingTests = 0
if (-not $SkipTests) {
    $xmls = Get-ChildItem (Join-Path $RepoRoot "app\build\test-results\testDebugUnitTest\TEST-*.xml") -ErrorAction SilentlyContinue
    foreach ($x in $xmls) {
        $doc = [xml](Get-Content $x.FullName)
        $passingTests += [int]$doc.testsuite.tests
    }
    Write-Ok "单元测试全部通过（$($xmls.Count) suites / $passingTests tests）"
}

Write-Step "4/7 生成发布包与校验 SHA-256"
$builtApk = Join-Path $RepoRoot "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path $builtApk)) {
    throw "未找到构建产物: $builtApk"
}
$outApk = Join-Path $RepoRoot $ApkName
Copy-Item -Path $builtApk -Destination $outApk -Force
$apkInfo = Get-Item $outApk
$sha256 = (Get-FileHash -Path $outApk -Algorithm SHA256).Hash.ToLowerInvariant()
$sizeMB = [Math]::Round($apkInfo.Length / 1MB, 2)
Write-Ok "已生成 $ApkName ($sizeMB MB / $($apkInfo.Length) bytes)"
Write-Ok "SHA-256: $sha256"

if ($BuildOnly) {
    Write-Step "本地打包完成（-BuildOnly）"
    Write-Host "APK 路径: $outApk" -ForegroundColor Green
    if (Test-Path $AdbPath) {
        $devLines = & $AdbPath devices | Select-String "\tdevice$"
        if ($devLines) {
            $doInstall = if ($AutoYes) { "y" } else { Read-Host "检测到已连接手机，是否直接 adb install -r 装机？[Y/n]" }
            if ([string]::IsNullOrWhiteSpace($doInstall) -or $doInstall.ToLower().StartsWith("y")) {
                Invoke-Native $AdbPath @("install", "-r", $outApk) | Out-Null
            }
        }
    }
    exit 0
}

Write-Step "5/7 更新 update.json 与 README.md"
$downloadUrl = "https://gitee.com/Ianzhyh/IMusic/releases/download/$Tag/$ApkName"
$githubDownloadUrl = "https://github.com/Ianzhyh/IMusic/releases/download/$Tag/$ApkName"
$updateObj = [ordered]@{
    versionCode       = $VersionCode
    versionName       = $Version
    downloadUrl       = $downloadUrl
    githubDownloadUrl = $githubDownloadUrl
    sha256            = $sha256
    size              = [long]$apkInfo.Length
    force             = $false
    changelog         = $Changelog
}
$updateJson = $updateObj | ConvertTo-Json -Depth 4
[System.IO.File]::WriteAllText((Join-Path $RepoRoot "update.json"), $updateJson + "`n", [System.Text.UTF8Encoding]::new($false))
Write-Ok "已更新 update.json（含 Gitee + GitHub 双源直链）-> $Tag"
Update-ReadmeBadges -NewName $Version -PassingTests $passingTests
}

if (-not $SkipPush) {
    Write-Step "6/7 Git 提交、打标签并推送至 Gitee & GitHub"
    if (-not $AutoYes) {
        Write-Host "当前待提交变更概览：" -ForegroundColor White
        Invoke-Native "git" @("status", "-s") -AllowNonZero | Out-Null
        $confirmPush = Read-Host "确认提交并推送至 Gitee/GitHub？[Y/n]"
        if (-not [string]::IsNullOrWhiteSpace($confirmPush) -and -not $confirmPush.ToLower().StartsWith("y")) {
            throw "用户取消提交与发版。"
        }
    }
    Invoke-Native "git" @("add", "-A") | Out-Null
    $staged = & git diff --cached --name-only
    if ($staged) {
        $commitMsg = "release: $Tag (versionCode $VersionCode)"
        Invoke-Native "git" @("commit", "-m", $commitMsg) | Out-Null
        Write-Ok "已提交: $commitMsg"
    } else {
        Write-Warn "工作区无新变更需要提交。"
    }

    Invoke-Native "git" @("tag", "-f", "-a", $Tag, "-m", "IMusic $Tag") | Out-Null
    Write-Ok "已打标签: $Tag"

    $remotes = @(& git remote)
    foreach ($r in $remotes) {
        Write-Host "推送 master 与 $Tag 至 $r ..." -ForegroundColor Gray
        Invoke-Native "git" @("push", $r, "master") | Out-Null
        Invoke-Native "git" @("push", $r, $Tag, "--force") | Out-Null
        Write-Ok "已同步至远端 $r"
    }
}

if (-not $SkipRelease) {
    Write-Step "7/7 发布 GitHub & Gitee Releases、上传 APK 并校验直链"
    $bt = [char]96
    $releaseTitle = "IMusic $Tag"
    $releaseBody = "## IMusic $Tag`n`n$Changelog`n`n---`n**SHA-256**：${bt}${sha256}${bt}`n**体积**：$sizeMB MB（$($apkInfo.Length) 字节）"
    $githubUrl = $null
    $giteeUrl  = $null

    if (-not $GiteeOnly) {
        $githubUrl = Publish-GitHubRelease -Tag $Tag -Title $releaseTitle -Body $releaseBody -ApkPath $outApk
    }

    try {
        $giteeUrl = Publish-GiteeRelease -Tag $Tag -Title $releaseTitle -Body $Changelog -ApkPath $outApk -ExpectedSize $apkInfo.Length -SkipUpload:$SkipGiteeUpload
    } catch {
        if ($GiteeOnly) { throw }
        Write-Warn "Gitee Release 上传暂未完成：$($_.Exception.Message)"
        Write-Warn "GitHub APK 已上线，客户端在 Gitee 未上传时会自动回退 GitHub；稍后关闭外网代理后执行 release.bat -GiteeOnly 即可一键补传 Gitee！"
    }

    Write-Host ""
    Write-Host "================ 发版汇总 ================" -ForegroundColor Green
    Write-Host "版本:    $Tag (versionCode=$VersionCode)"
    Write-Host "产物:    $outApk ($sizeMB MB)"
    Write-Host "SHA-256: $sha256"
    if ($githubUrl) { Write-Host "GitHub:  $githubUrl" }
    if ($giteeUrl)  { Write-Host "Gitee:   $giteeUrl" }
    Write-Host "国内直链: $downloadUrl"
    Write-Host "海外直链: $githubDownloadUrl"
    Write-Host "==========================================" -ForegroundColor Green
}

# 如已连接 ADB 手机，顺手询问是否装机
if (Test-Path $AdbPath) {
    $devLines = & $AdbPath devices | Select-String "\tdevice$"
    if ($devLines) {
        $doInstall = if ($AutoYes) { "n" } else { Read-Host "检测到已连接手机，是否立即安装 $ApkName 到手机？[Y/n]" }
        if ([string]::IsNullOrWhiteSpace($doInstall) -or $doInstall.ToLower().StartsWith("y")) {
            Invoke-Native $AdbPath @("install", "-r", $outApk) | Out-Null
        }
    }
}
