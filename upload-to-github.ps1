#Requires -Version 5.1
<#
.SYNOPSIS
    一键把 Roxy 1.1（链接收藏家）上传到 GitHub。

.DESCRIPTION
    双击同目录的「一键上传GitHub.cmd」即可。脚本会：
      1. 检测系统 Git / GitHub CLI（gh），没有就把便携版下载到 .tools/（无需安装、不写入系统）；
      2. 若尚未登录 GitHub，调用 gh 的浏览器设备授权流程（需提前在浏览器登录 GitHub 账号）；
      3. 在项目根目录初始化 Git 仓库并提交（遵守 .gitignore，不会上传缓存、工具、本地配置）；
      4. 在 GitHub 创建仓库（默认 Roxy-LinkSaver，公开）并推送；若仓库已存在则直接推送更新。

    账号不会写入任何文件；登录凭据由 gh 自己保存在系统凭据管理器中。

.PARAMETER RepoName
    GitHub 仓库名，默认 Roxy-LinkSaver。

.PARAMETER Visibility
    仓库可见性：public（默认）或 private。

.PARAMETER CommitMessage
    本次提交说明；留空时使用 "Release <versionName>"。

.PARAMETER Description
    新建仓库时填写的仓库描述。

.PARAMETER PrepareOnly
    只做准备：下载便携工具、初始化本地仓库并创建提交，不登录、不访问 GitHub、不上传。
    用于在没有 GitHub 账号的环境中验证脚本与仓库内容。

.PARAMETER NoOpen
    上传成功后不自动打开浏览器。

.EXAMPLE
    .\upload-to-github.ps1 -PrepareOnly

.EXAMPLE
    .\upload-to-github.ps1 -RepoName "My-LinkSaver" -Visibility private
#>
[CmdletBinding()]
param(
    [string]$RepoName = "Roxy-LinkSaver",
    [ValidateSet("public", "private")]
    [string]$Visibility = "public",
    [string]$CommitMessage = "",
    [string]$Description = "Roxy 1.1 - Android app that saves images and videos from WeChat articles, Xiaohongshu and Douyin share links to the system gallery.",
    [switch]$PrepareOnly,
    [switch]$NoOpen
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
try {
    # Windows PowerShell 5.1 defaults to TLS 1.0 on some machines; GitHub needs TLS 1.2+.
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
} catch {
}

$script:Root = if ($PSScriptRoot) { $PSScriptRoot } else { Split-Path -Parent $MyInvocation.MyCommand.Path }
$script:ToolsDir = Join-Path $script:Root ".tools"
$script:DownloadsDir = Join-Path $script:ToolsDir "downloads"
$script:Git = $null
$script:Gh = $null

# Fallbacks used when the unauthenticated GitHub API is rate-limited or unavailable.
$script:FallbackGhVersion = "2.108.0"
$script:FallbackGitTag = "v2.56.1.windows.2"
$script:FallbackGitVersion = "2.56.1.2"

function Write-Step {
    param([string]$Message)
    Write-Host ""
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Write-Info {
    param([string]$Message)
    Write-Host "    $Message"
}

function Get-Architecture {
    if ($env:PROCESSOR_ARCHITECTURE -eq "ARM64") { return "arm64" }
    if ($env:PROCESSOR_ARCHITEW6432 -eq "ARM64") { return "arm64" }
    return "amd64"
}

function Add-PathEntry {
    param([string]$Directory)
    if ([string]::IsNullOrWhiteSpace($Directory)) { return }
    if (-not (Test-Path -LiteralPath $Directory)) { return }
    $entries = $env:PATH -split ';'
    if ($entries -notcontains $Directory) {
        $env:PATH = "$Directory;$env:PATH"
    }
}

# Run an executable and return { ExitCode, Output } without throwing on non-zero exit.
function Invoke-Capture {
    param(
        [Parameter(Mandatory = $true)][string]$Exe,
        [string[]]$Arguments = @()
    )
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $lines = @(& $Exe @Arguments 2>&1)
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    $text = (($lines | ForEach-Object { "$_" }) -join "`n").Trim()
    return [pscustomobject]@{
        ExitCode = [int]$code
        Output   = $text
    }
}

# Run an executable and throw with a readable message when it fails.
function Invoke-Checked {
    param(
        [Parameter(Mandatory = $true)][string]$Exe,
        [string[]]$Arguments = @()
    )
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & $Exe @Arguments
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($code -ne 0) {
        $rendered = ($Arguments | ForEach-Object {
            if ($_ -match '\s') { '"' + $_ + '"' } else { $_ }
        }) -join ' '
        throw "命令执行失败（退出码 $code）：$Exe $rendered"
    }
}

function Get-AppVersion {
    $gradleFile = Join-Path $script:Root "LinkSaver\app\build.gradle.kts"
    if (Test-Path -LiteralPath $gradleFile) {
        $match = Select-String -LiteralPath $gradleFile -Pattern 'versionName\s*=\s*"([^"]+)"' | Select-Object -First 1
        if ($null -ne $match -and $match.Matches.Count -gt 0) {
            return $match.Matches[0].Groups[1].Value
        }
    }
    return "Roxy 1.1"
}

function Resolve-ReleaseAsset {
    param(
        [Parameter(Mandatory = $true)][string]$Repository,
        [Parameter(Mandatory = $true)][string]$AssetPattern,
        [Parameter(Mandatory = $true)][string]$FallbackName,
        [Parameter(Mandatory = $true)][string]$FallbackUrl
    )
    try {
        $headers = @{
            "User-Agent" = "Roxy-LinkSaver-Uploader"
            "Accept"     = "application/vnd.github+json"
        }
        $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repository/releases/latest" -Headers $headers -TimeoutSec 30
        $asset = @($release.assets) | Where-Object { $_.name -match $AssetPattern } | Select-Object -First 1
        if ($null -ne $asset) {
            return [pscustomobject]@{
                Name = [string]$asset.name
                Url  = [string]$asset.browser_download_url
            }
        }
        Write-Warning "在 $Repository 最新发布中未找到 $AssetPattern，改用固定版本。"
    } catch {
        Write-Warning "查询 $Repository 最新版本失败，改用固定版本下载。"
    }
    return [pscustomobject]@{
        Name = $FallbackName
        Url  = $FallbackUrl
    }
}

function Receive-File {
    param(
        [Parameter(Mandatory = $true)][string]$Url,
        [Parameter(Mandatory = $true)][string]$Destination
    )
    if ((Test-Path -LiteralPath $Destination) -and ((Get-Item -LiteralPath $Destination).Length -gt 0)) {
        Write-Info "使用已下载的压缩包：$(Split-Path -Leaf $Destination)"
        return
    }
    $parent = Split-Path -Parent $Destination
    if (-not (Test-Path -LiteralPath $parent)) {
        New-Item -ItemType Directory -Path $parent -Force | Out-Null
    }
    $leaf = Split-Path -Leaf $Destination
    Write-Info "下载 $leaf …"
    $curl = Get-Command curl.exe -ErrorAction SilentlyContinue
    if ($null -ne $curl) {
        $previous = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        try {
            & $curl.Source @("--fail", "--location", "--silent", "--show-error", "--retry", "3", "--retry-delay", "2", "--output", $Destination, $Url)
            $code = $LASTEXITCODE
        } finally {
            $ErrorActionPreference = $previous
        }
        if ($code -ne 0) {
            if (Test-Path -LiteralPath $Destination) {
                Remove-Item -LiteralPath $Destination -Force -ErrorAction SilentlyContinue
            }
            throw "下载失败（curl 退出码 $code）：$Url"
        }
    } else {
        Invoke-WebRequest -Uri $Url -OutFile $Destination -UseBasicParsing
    }
}

function Expand-ZipArchive {
    param(
        [Parameter(Mandatory = $true)][string]$ZipPath,
        [Parameter(Mandatory = $true)][string]$Destination
    )
    New-Item -ItemType Directory -Path $Destination -Force | Out-Null
    # tar.exe (bsdtar) ships with Windows 10 1803+ and extracts zip files much faster
    # than Expand-Archive; fall back to Expand-Archive when it is absent or fails.
    $tar = Get-Command tar.exe -ErrorAction SilentlyContinue
    if ($null -ne $tar) {
        $previous = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        try {
            & $tar.Source @("-xf", $ZipPath, "-C", $Destination) 2>$null
            $code = $LASTEXITCODE
        } finally {
            $ErrorActionPreference = $previous
        }
        if ($code -eq 0) { return }
        Write-Warning "tar 解压失败，改用 Expand-Archive。"
    }
    try {
        Expand-Archive -LiteralPath $ZipPath -DestinationPath $Destination -Force
    } catch {
        throw "解压 $ZipPath 失败：$($_.Exception.Message)。请删除 .tools\downloads 后重试。"
    }
}

function Install-PortableGh {
    $ghDir = Join-Path $script:ToolsDir "gh"
    $existing = Get-ChildItem -LiteralPath $ghDir -Recurse -Filter "gh.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -ne $existing) { return $existing.FullName }

    Write-Step "未检测到 GitHub CLI（gh），下载便携版到 .tools\gh"
    $arch = Get-Architecture
    $pattern = "^gh_.*_windows_" + $arch + "\.zip$"
    $fallbackName = "gh_" + $script:FallbackGhVersion + "_windows_" + $arch + ".zip"
    $fallbackUrl = "https://github.com/cli/cli/releases/download/v" + $script:FallbackGhVersion + "/" + $fallbackName
    $asset = Resolve-ReleaseAsset -Repository "cli/cli" -AssetPattern $pattern -FallbackName $fallbackName -FallbackUrl $fallbackUrl
    $zipPath = Join-Path $script:DownloadsDir $asset.Name
    Receive-File -Url $asset.Url -Destination $zipPath
    if (Test-Path -LiteralPath $ghDir) {
        Remove-Item -LiteralPath $ghDir -Recurse -Force
    }
    Write-Info "解压 GitHub CLI …"
    Expand-ZipArchive -ZipPath $zipPath -Destination $ghDir
    $existing = Get-ChildItem -LiteralPath $ghDir -Recurse -Filter "gh.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -eq $existing) { throw "GitHub CLI 解压后未找到 gh.exe。" }
    return $existing.FullName
}

function Install-PortableGit {
    $gitDir = Join-Path $script:ToolsDir "git"
    $existing = Get-ChildItem -LiteralPath $gitDir -Recurse -Filter "git.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -ne $existing) {
        Add-PathEntry (Join-Path $gitDir "cmd")
        Add-PathEntry (Join-Path $gitDir "mingw64\bin")
        return $existing.FullName
    }

    Write-Step "未检测到 Git，下载便携版 MinGit 到 .tools\git"
    $arch = Get-Architecture
    if ($arch -eq "arm64") {
        $pattern = "^MinGit-.*-arm64\.zip$"
        $suffix = "arm64"
    } else {
        $pattern = "^MinGit-.*-64-bit\.zip$"
        $suffix = "64-bit"
    }
    $fallbackName = "MinGit-" + $script:FallbackGitVersion + "-" + $suffix + ".zip"
    $fallbackUrl = "https://github.com/git-for-windows/git/releases/download/" + $script:FallbackGitTag + "/" + $fallbackName
    $asset = Resolve-ReleaseAsset -Repository "git-for-windows/git" -AssetPattern $pattern -FallbackName $fallbackName -FallbackUrl $fallbackUrl
    $zipPath = Join-Path $script:DownloadsDir $asset.Name
    Receive-File -Url $asset.Url -Destination $zipPath
    if (Test-Path -LiteralPath $gitDir) {
        Remove-Item -LiteralPath $gitDir -Recurse -Force
    }
    Write-Info "解压 Git（MinGit）…"
    Expand-ZipArchive -ZipPath $zipPath -Destination $gitDir
    $existing = Get-ChildItem -LiteralPath $gitDir -Recurse -Filter "git.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -eq $existing) { throw "Git 解压后未找到 git.exe。" }
    Add-PathEntry (Join-Path $gitDir "cmd")
    Add-PathEntry (Join-Path $gitDir "mingw64\bin")
    return $existing.FullName
}

function Set-OriginRemote {
    param([Parameter(Mandatory = $true)][string]$RemoteUrl)
    $remoteInfo = Invoke-Capture -Exe $script:Git -Arguments @("remote", "get-url", "origin")
    if ($remoteInfo.ExitCode -eq 0) {
        $current = $remoteInfo.Output.Trim()
        if ($current -ne $RemoteUrl) {
            Invoke-Checked -Exe $script:Git -Arguments @("remote", "set-url", "origin", $RemoteUrl)
            Write-Info "已更新 origin 地址。"
        }
    } else {
        Invoke-Checked -Exe $script:Git -Arguments @("remote", "add", "origin", $RemoteUrl)
        Write-Info "已添加 origin 远端。"
    }
}

# Validate the repository name before downloading tools.
$RepoName = $RepoName.Trim()
if ($RepoName -notmatch '^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$') {
    Write-Host "仓库名不合法：只能包含字母、数字、点、下划线和连字符，以字母或数字开头，长度 1-100。" -ForegroundColor Red
    exit 1
}
if (-not (Test-Path -LiteralPath (Join-Path $script:Root "LinkSaver\gradlew.bat"))) {
    Write-Host "未找到 LinkSaver 工程。请把本脚本放在 link-saver 目录（与 LinkSaver、README.md 同级）后再运行。" -ForegroundColor Red
    exit 1
}

Push-Location -LiteralPath $script:Root
try {
    Write-Host ""
    Write-Host "Roxy 1.1 一键上传 GitHub" -ForegroundColor White
    Write-Host "项目目录：$script:Root"
    if ($PrepareOnly) {
        Write-Host "模式：本地准备（-PrepareOnly，不登录、不上传）" -ForegroundColor Yellow
    } else {
        Write-Host "目标仓库：$RepoName（$Visibility）"
    }

    # ---------------------------------------------------------------
    # 1. Git / GitHub CLI
    # ---------------------------------------------------------------
    Write-Step "准备 Git 与 GitHub CLI"
    $systemGit = Get-Command git.exe -ErrorAction SilentlyContinue
    if ($null -ne $systemGit) {
        $script:Git = $systemGit.Source
        Write-Info "使用系统 Git：$script:Git"
    } else {
        $script:Git = Install-PortableGit
        Write-Info "使用便携版 Git：$script:Git"
    }
    if (-not (Test-Path -LiteralPath $script:Git)) { throw "Git 路径无效：$script:Git" }

    if ($PrepareOnly) {
        Write-Info "本地准备模式不需要 GitHub CLI，跳过 gh 准备。"
    } else {
        $systemGh = Get-Command gh.exe -ErrorAction SilentlyContinue
        if ($null -ne $systemGh) {
            $script:Gh = $systemGh.Source
            Write-Info "使用系统 GitHub CLI：$script:Gh"
        } else {
            $script:Gh = Install-PortableGh
            Write-Info "使用便携版 GitHub CLI：$script:Gh"
            Add-PathEntry (Split-Path -Parent $script:Gh)
        }
        if (-not (Test-Path -LiteralPath $script:Gh)) { throw "GitHub CLI 路径无效：$script:Gh" }
    }

    $gitVersionInfo = Invoke-Capture -Exe $script:Git -Arguments @("--version")
    if ($gitVersionInfo.ExitCode -ne 0) { throw "Git 无法运行：$($gitVersionInfo.Output)" }
    Write-Info $gitVersionInfo.Output

    # ---------------------------------------------------------------
    # 2. GitHub login + identity
    # ---------------------------------------------------------------
    $realMode = -not $PrepareOnly
    $login = "Roxy"
    $userId = ""

    if ($realMode) {
        Write-Step "检查 GitHub 登录状态"
        $ghVersionInfo = Invoke-Capture -Exe $script:Gh -Arguments @("--version")
        if ($ghVersionInfo.ExitCode -ne 0) { throw "GitHub CLI 无法运行：$($ghVersionInfo.Output)" }
        Write-Info ($ghVersionInfo.Output -split "`n")[0]

        $authStatus = Invoke-Capture -Exe $script:Gh -Arguments @("auth", "status", "--hostname", "github.com")
        if ($authStatus.ExitCode -ne 0) {
            Write-Info "尚未登录 GitHub。接下来由 GitHub CLI 打开浏览器完成设备授权。"
            Write-Info "请先在浏览器登录你的 GitHub 账号；终端显示一次性验证码后按回车即可打开授权页面。"
            $previous = $ErrorActionPreference
            $ErrorActionPreference = "Continue"
            try {
                & $script:Gh @("auth", "login", "--hostname", "github.com", "--git-protocol", "https", "--web")
                $loginCode = $LASTEXITCODE
            } finally {
                $ErrorActionPreference = $previous
            }
            if ($loginCode -ne 0) {
                throw "GitHub 登录没有完成。请重新运行脚本，并在浏览器中完成账号授权。"
            }
            $previous = $ErrorActionPreference
            $ErrorActionPreference = "Continue"
            try {
                & $script:Gh @("auth", "setup-git")
                $setupCode = $LASTEXITCODE
            } finally {
                $ErrorActionPreference = $previous
            }
            if ($setupCode -ne 0) {
                Write-Warning "gh auth setup-git 未成功，继续使用 HTTPS 推送。"
            }
            $authStatus = Invoke-Capture -Exe $script:Gh -Arguments @("auth", "status", "--hostname", "github.com")
            if ($authStatus.ExitCode -ne 0) {
                Write-Host $authStatus.Output
                throw "GitHub 登录状态校验失败。"
            }
        } else {
            Write-Info "已登录 GitHub。"
        }

        $loginInfo = Invoke-Capture -Exe $script:Gh -Arguments @("api", "user", "--jq", ".login")
        if ($loginInfo.ExitCode -ne 0) { throw "无法读取 GitHub 用户信息：$($loginInfo.Output)" }
        $login = $loginInfo.Output.Trim()
        if ([string]::IsNullOrWhiteSpace($login)) { throw "GitHub 返回的登录名为空。" }
        $idInfo = Invoke-Capture -Exe $script:Gh -Arguments @("api", "user", "--jq", ".id")
        if ($idInfo.ExitCode -eq 0) { $userId = $idInfo.Output.Trim() }
        Write-Info "当前 GitHub 账号：$login"
    } else {
        Write-Step "本地准备模式"
        Write-Info "跳过 GitHub 登录；使用占位提交身份 Roxy。"
    }

    # ---------------------------------------------------------------
    # 3. Local repository + commit
    # ---------------------------------------------------------------
    Write-Step "初始化本地 Git 仓库并提交"
    if (-not (Test-Path -LiteralPath (Join-Path $script:Root ".git"))) {
        $initInfo = Invoke-Capture -Exe $script:Git -Arguments @("init", "-b", "main")
        if ($initInfo.ExitCode -ne 0) {
            # Older Git without "git init -b".
            Invoke-Checked -Exe $script:Git -Arguments @("init")
            Invoke-Checked -Exe $script:Git -Arguments @("symbolic-ref", "HEAD", "refs/heads/main")
        }
        Write-Info "已执行 git init（main 分支）。"
    } else {
        Write-Info "检测到已有 .git，继续使用当前仓库。"
    }

    $nameInfo = Invoke-Capture -Exe $script:Git -Arguments @("config", "--get", "user.name")
    $gitName = $nameInfo.Output.Trim()
    if ($nameInfo.ExitCode -ne 0 -or [string]::IsNullOrWhiteSpace($gitName)) {
        $gitName = if ($realMode) { $login } else { "Roxy" }
        Invoke-Checked -Exe $script:Git -Arguments @("config", "user.name", $gitName)
    }
    $emailInfo = Invoke-Capture -Exe $script:Git -Arguments @("config", "--get", "user.email")
    $gitEmail = $emailInfo.Output.Trim()
    if ($emailInfo.ExitCode -ne 0 -or [string]::IsNullOrWhiteSpace($gitEmail)) {
        if ([string]::IsNullOrWhiteSpace($userId)) {
            $gitEmail = "$login" + "@users.noreply.github.com"
        } else {
            $gitEmail = $userId + "+" + $login + "@users.noreply.github.com"
        }
        Invoke-Checked -Exe $script:Git -Arguments @("config", "user.email", $gitEmail)
    }
    Write-Info "提交身份：$gitName <$gitEmail>"

    Invoke-Checked -Exe $script:Git -Arguments @("add", "-A")
    $statusInfo = Invoke-Capture -Exe $script:Git -Arguments @("status", "--porcelain")
    $hasChanges = -not [string]::IsNullOrWhiteSpace($statusInfo.Output)
    $headInfo = Invoke-Capture -Exe $script:Git -Arguments @("rev-parse", "--verify", "HEAD")
    $hasHead = ($headInfo.ExitCode -eq 0)
    $appVersion = Get-AppVersion
    $message = $CommitMessage
    if ([string]::IsNullOrWhiteSpace($message)) { $message = "Release " + $appVersion }

    if ($hasChanges) {
        Invoke-Checked -Exe $script:Git -Arguments @("commit", "-m", $message)
        Write-Info "已提交：$message"
    } elseif (-not $hasHead) {
        Invoke-Checked -Exe $script:Git -Arguments @("commit", "--allow-empty", "-m", "Initial commit")
        Write-Info "已创建空提交：Initial commit"
    } else {
        Write-Info "没有新的改动，跳过提交。"
    }
    $headLog = Invoke-Capture -Exe $script:Git -Arguments @("log", "-1", "--oneline")
    if ($headLog.ExitCode -eq 0) { Write-Info ("当前提交：" + $headLog.Output) }

    if ($PrepareOnly) {
        Write-Host ""
        Write-Host "本地准备完成：已创建 Git 提交，但未登录 GitHub、未上传。" -ForegroundColor Green
        Write-Host "要正式上传，请去掉 -PrepareOnly（或直接双击 一键上传GitHub.cmd）重新运行。"
        exit 0
    }

    # ---------------------------------------------------------------
    # 4. Create / reuse repository and push
    # ---------------------------------------------------------------
    Write-Step "上传到 GitHub"
    $repoSlug = $login + "/" + $RepoName
    $repoUrl = "https://github.com/" + $repoSlug
    $viewInfo = Invoke-Capture -Exe $script:Gh -Arguments @("repo", "view", $repoSlug, "--json", "nameWithOwner", "--jq", ".nameWithOwner")
    if ($viewInfo.ExitCode -eq 0) {
        Write-Info "目标仓库已存在：$repoUrl"
        Write-Info "推送当前提交到 origin …"
        Set-OriginRemote -RemoteUrl ($repoUrl + ".git")
        Invoke-Checked -Exe $script:Git -Arguments @("push", "-u", "origin", "HEAD")
    } else {
        Write-Info "新建 $Visibility 仓库 $repoSlug 并推送 …"
        $previous = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        try {
            & $script:Gh @("repo", "create", $RepoName, ("--" + $Visibility), "--description", $Description, "--source", ".", "--remote", "origin", "--push")
            $createCode = $LASTEXITCODE
        } finally {
            $ErrorActionPreference = $previous
        }
        if ($createCode -ne 0) {
            $checkInfo = Invoke-Capture -Exe $script:Gh -Arguments @("repo", "view", $repoSlug, "--json", "nameWithOwner")
            if ($checkInfo.ExitCode -ne 0) {
                throw "创建 GitHub 仓库失败（gh 退出码 $createCode）。请确认网络正常、仓库名未被占用，并检查登录账号权限。"
            }
            Write-Warning "仓库已创建，但 gh 自动推送未成功，改用 git 继续推送。"
            Set-OriginRemote -RemoteUrl ($repoUrl + ".git")
            Invoke-Checked -Exe $script:Git -Arguments @("push", "-u", "origin", "HEAD")
        }
    }

    Write-Host ""
    Write-Host "上传成功！" -ForegroundColor Green
    Write-Host "仓库地址：$repoUrl"
    Write-Host "如浏览器没有自动打开，请手动访问上面的地址。"
    if (-not $NoOpen) {
        try {
            Start-Process $repoUrl
        } catch {
            Write-Warning "无法自动打开浏览器：$($_.Exception.Message)"
        }
    }
} catch {
    Write-Host ""
    Write-Host "操作失败：$($_.Exception.Message)" -ForegroundColor Red
    Write-Host "排查提示：确认网络可以访问 github.com；首次登录需在浏览器完成设备授权；-PrepareOnly 仅准备本地仓库。"
    exit 1
} finally {
    Pop-Location
}
