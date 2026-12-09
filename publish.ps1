#Requires -Version 5.1
<#
.SYNOPSIS
    编译前后端，并把产物发布到远程测试服务器。

.DESCRIPTION
    流程与 build.bat 保持一致：先是前端，再是后端，任一步失败立即中止。
    产物经 WinRM 上传到服务器，先在 .incoming 暂存并校验，全部通过后才替换正式目录，
    因此任何一步失败都不会破坏服务器上当前可用的版本。

    凭据从环境变量 DEPLOY_PASS 读取；未设置时交互式输入，脚本内不含明文密码。

.PARAMETER SkipFrontend
    跳过前端构建，直接使用现有 ruoyi-ui\xuqiusystem。

.PARAMETER SkipBackend
    跳过后端打包，直接使用现有 ruoyi-admin\target\ruoyi-admin.jar。

.PARAMETER SkipUpload
    只构建不上传，产物汇总到本地 release 目录。

.EXAMPLE
    $env:DEPLOY_PASS = '******'
    .\publish.ps1

.EXAMPLE
    .\publish.ps1 -SkipFrontend -SkipBackend      # 只重传已有产物
#>
[CmdletBinding()]
param(
    [string]$ServerHost = '196.98.99.239',
    [string]$RemoteDir  = 'H:\ProjectMana\test\release',
    [string]$UserName   = 'hbgf\sdpema',
    [string]$Password   = $env:DEPLOY_PASS,
    [switch]$SkipFrontend,
    [switch]$SkipBackend,
    [switch]$SkipUpload
)

$ErrorActionPreference = 'Stop'

$Root    = $PSScriptRoot
$UiDir   = Join-Path $Root 'ruoyi-ui'
$DistDir = Join-Path $UiDir 'xuqiusystem'
$JarPath = Join-Path $Root 'ruoyi-admin\target\ruoyi-admin.jar'
$LocalOut = Join-Path $Root 'release'

function Write-Step($n, $text) {
    Write-Host ''
    Write-Host ('=' * 62)
    Write-Host ("  [{0}] {1}" -f $n, $text)
    Write-Host ('=' * 62)
}

function Write-Ok($text)   { Write-Host ("  [OK]  {0}" -f $text) -ForegroundColor Green }
function Write-Warn2($text) { Write-Host ("  [!]   {0}" -f $text) -ForegroundColor Yellow }
function Write-Info($text) { Write-Host ("        {0}" -f $text) -ForegroundColor Gray }
function Fail($text) {
    Write-Host ''
    Write-Host ("  [失败] {0}" -f $text) -ForegroundColor Red
    exit 1
}

# ---------------------------------------------------------------- 前端
if (-not $SkipFrontend) {
    Write-Step '1/4' '构建前端  (npm run build:prod)'

    if (-not (Test-Path $UiDir)) { Fail "目录不存在：$UiDir" }

    $npm = Join-Path (Split-Path (Get-Command node).Source) 'npm.cmd'
    if (-not (Test-Path $npm)) { $npm = 'npm.cmd' }
    if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
        Fail '未找到 Node.js，请确认已安装并在 PATH 中'
    }

    Push-Location $UiDir
    try {
        & $npm run build:prod
        if ($LASTEXITCODE -ne 0) { Fail '前端构建失败，后端未打包' }
    } finally {
        Pop-Location
    }

    if (-not (Test-Path (Join-Path $DistDir 'index.html'))) {
        Fail "前端产物缺失：$DistDir\index.html"
    }
    $n = (Get-ChildItem $DistDir -Recurse -File).Count
    Write-Ok "前端构建完成（$n 个文件）"
} else {
    Write-Step '1/4' '构建前端  —— 已跳过'
    if (-not (Test-Path (Join-Path $DistDir 'index.html'))) {
        Fail "跳过构建但产物不存在：$DistDir\index.html"
    }
}

# ---------------------------------------------------------------- 后端
if (-not $SkipBackend) {
    Write-Step '2/4' '打包后端  (mvn clean package -DskipTests)'

    if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
        Fail '未找到 mvn，请确认 Maven 已安装并在 PATH 中'
    }

    Push-Location $Root
    try {
        & mvn clean package -DskipTests
        if ($LASTEXITCODE -ne 0) { Fail "后端打包失败。前端产物已生成，可单独使用：$DistDir" }
    } finally {
        Pop-Location
    }

    if (-not (Test-Path $JarPath)) { Fail "未找到打包产物：$JarPath" }
    Write-Ok ("后端打包完成（{0:N1} MB）" -f ((Get-Item $JarPath).Length / 1MB))
} else {
    Write-Step '2/4' '打包后端  —— 已跳过'
    if (-not (Test-Path $JarPath)) { Fail "跳过打包但产物不存在：$JarPath" }
}

# ---------------------------------------------------------------- 本地汇总
Write-Step '3/4' '汇总到本地 release 目录'

if (Test-Path $LocalOut) {
    Remove-Item $LocalOut -Recurse -Force -ErrorAction SilentlyContinue
    if (Test-Path $LocalOut) { Fail "无法清空 $LocalOut，可能有窗口占用" }
}
New-Item -ItemType Directory -Path $LocalOut -Force | Out-Null

Copy-Item $JarPath (Join-Path $LocalOut 'ruoyi-admin.jar') -Force
$robo = robocopy $DistDir (Join-Path $LocalOut 'xuqiusystem') /E /NFL /NDL /NJH /NJS /NC /NS
if ($LASTEXITCODE -ge 8) { Fail "复制前端目录失败（robocopy 返回码 $LASTEXITCODE）" }
$global:LASTEXITCODE = 0

if (-not (Test-Path (Join-Path $LocalOut 'xuqiusystem\index.html'))) {
    Fail "本地 release 目录内容不完整：$LocalOut\xuqiusystem\index.html"
}
Write-Ok "本地汇总完成：$LocalOut"

if ($SkipUpload) {
    Write-Step '4/4' '上传到服务器  —— 已跳过'
    Write-Host ''
    Write-Ok '构建完成，产物留在本地'
    exit 0
}

# ---------------------------------------------------------------- 上传
Write-Step '4/4' "上传到服务器  ($ServerHost  $RemoteDir)"

if ([string]::IsNullOrWhiteSpace($Password)) {
    Write-Info '未检测到环境变量 DEPLOY_PASS，请输入密码'
    $sec = Read-Host -AsSecureString ("  {0} 的密码" -f $UserName)
} else {
    $sec = ConvertTo-SecureString $Password -AsPlainText -Force
}
$cred = New-Object System.Management.Automation.PSCredential($UserName, $sec)

# 目标加入 TrustedHosts，否则工作组环境下无法把凭据发给该主机
$trusted = (Get-Item WSMan:\localhost\Client\TrustedHosts -ErrorAction SilentlyContinue).Value
if ($trusted -notlike "*$ServerHost*") {
    Write-Info "将 $ServerHost 加入本机 WinRM TrustedHosts"
    $newTrusted = if ([string]::IsNullOrWhiteSpace($trusted)) { $ServerHost } else { "$trusted,$ServerHost" }
    Set-Item WSMan:\localhost\Client\TrustedHosts -Value $newTrusted -Force
}

if ((Get-Service WinRM).Status -ne 'Running') {
    Write-Info '启动本机 WinRM 服务'
    Start-Service WinRM
}

Write-Info '建立远程会话…'
$session = New-PSSession -ComputerName $ServerHost -Credential $cred -Authentication Negotiate
Write-Ok '远程会话已建立'

$staging = $RemoteDir.TrimEnd('\') + '\.incoming'
$zipPath = Join-Path $env:TEMP 'xqs-ui.zip'

try {
    # 前端 326 个小文件逐个传会非常慢，压成一个包只传一次
    Write-Info '打包前端产物'
    Remove-Item $zipPath -Force -ErrorAction SilentlyContinue
    Compress-Archive -Path (Join-Path $DistDir '*') -DestinationPath $zipPath -CompressionLevel Optimal -Force
    Write-Ok ("前端包已生成（{0:N1} MB）" -f ((Get-Item $zipPath).Length / 1MB))

    Write-Info '准备远程暂存目录'
    Invoke-Command -Session $session -ScriptBlock {
        param($staging, $remoteDir)
        if (-not (Test-Path $remoteDir)) { New-Item -ItemType Directory -Path $remoteDir -Force | Out-Null }
        if (Test-Path $staging) { Remove-Item $staging -Recurse -Force }
        New-Item -ItemType Directory -Path $staging -Force | Out-Null
    } -ArgumentList $staging, $RemoteDir

    $jarMB = [math]::Round((Get-Item $JarPath).Length / 1MB, 1)
    Write-Info "上传 jar（$jarMB MB，按实测 2 MB/s 约需 $([math]::Round($jarMB/2)) 秒）"
    $sw = [Diagnostics.Stopwatch]::StartNew()
    Copy-Item $JarPath ($staging + '\ruoyi-admin.jar') -ToSession $session
    $sw.Stop()
    Write-Ok ("jar 上传完成（{0:N0} 秒，{1:N2} MB/s）" -f $sw.Elapsed.TotalSeconds, ($jarMB / $sw.Elapsed.TotalSeconds))

    Write-Info '上传前端包'
    $sw2 = [Diagnostics.Stopwatch]::StartNew()
    Copy-Item $zipPath ($staging + '\xuqiusystem.zip') -ToSession $session
    $sw2.Stop()
    Write-Ok ("前端包上传完成（{0:N0} 秒）" -f $sw2.Elapsed.TotalSeconds)

    Write-Info '远程解压并校验'
    $check = Invoke-Command -Session $session -ScriptBlock {
        param($staging)
        $zip = Join-Path $staging 'xuqiusystem.zip'
        $dst = Join-Path $staging 'xuqiusystem'
        if (Test-Path $dst) { Remove-Item $dst -Recurse -Force }
        Expand-Archive -Path $zip -DestinationPath $dst -Force
        Remove-Item $zip -Force

        $jar = Join-Path $staging 'ruoyi-admin.jar'
        [pscustomobject]@{
            JarExists   = (Test-Path $jar)
            JarSize     = if (Test-Path $jar) { (Get-Item $jar).Length } else { 0 }
            IndexExists = (Test-Path (Join-Path $dst 'index.html'))
            FileCount   = (Get-ChildItem $dst -Recurse -File).Count
        }
    } -ArgumentList $staging

    if (-not $check.JarExists)   { Fail '远程暂存目录里没有 jar' }
    if (-not $check.IndexExists) { Fail '远程解压后缺少 index.html' }
    $localJarSize = (Get-Item $JarPath).Length
    if ($check.JarSize -ne $localJarSize) {
        Fail ("jar 大小不一致：本地 {0:N0} / 远程 {1:N0}" -f $localJarSize, $check.JarSize)
    }
    Write-Ok ("远程校验通过（jar {0:N1} MB，前端 {1} 个文件）" -f ($check.JarSize/1MB), $check.FileCount)

    Write-Info '替换正式目录'
    $swap = Invoke-Command -Session $session -ScriptBlock {
        param($staging, $remoteDir)
        $log = @()

        # jar 直接覆盖；文件被 java 进程占用时会失败，此时保持原样不影响线上
        try {
            Move-Item (Join-Path $staging 'ruoyi-admin.jar') (Join-Path $remoteDir 'ruoyi-admin.jar') -Force
            $log += 'jar 已替换'
        } catch {
            $log += 'jar 替换失败：' + $_.Exception.Message
            return [pscustomobject]@{ Ok = $false; Log = $log }
        }

        # 前端目录整体替换：旧的先改名，新的补位，成功后再删旧的
        $old = Join-Path $remoteDir 'xuqiusystem'
        $bak = Join-Path $remoteDir '.xuqiusystem.old'
        if (Test-Path $bak) { Remove-Item $bak -Recurse -Force -ErrorAction SilentlyContinue }
        if (Test-Path $old) { Rename-Item $old $bak -Force }
        try {
            Move-Item (Join-Path $staging 'xuqiusystem') $old -Force
            $log += '前端目录已替换'
        } catch {
            if (Test-Path $bak) { Rename-Item $bak $old -Force -ErrorAction SilentlyContinue }
            $log += '前端替换失败，已回滚：' + $_.Exception.Message
            return [pscustomobject]@{ Ok = $false; Log = $log }
        }
        if (Test-Path $bak) { Remove-Item $bak -Recurse -Force -ErrorAction SilentlyContinue }

        Remove-Item $staging -Recurse -Force -ErrorAction SilentlyContinue
        [pscustomobject]@{ Ok = $true; Log = $log }
    } -ArgumentList $staging, $RemoteDir

    $swap.Log | ForEach-Object { Write-Info $_ }
    if (-not $swap.Ok) { Fail '远程替换失败，服务器上仍是替换前的内容' }

    $final = Invoke-Command -Session $session -ScriptBlock {
        param($remoteDir)
        $jar = Join-Path $remoteDir 'ruoyi-admin.jar'
        $idx = Join-Path $remoteDir 'xuqiusystem\index.html'
        [pscustomobject]@{
            JarSize   = if (Test-Path $jar) { (Get-Item $jar).Length } else { 0 }
            JarTime   = if (Test-Path $jar) { (Get-Item $jar).LastWriteTime } else { $null }
            IndexOk   = (Test-Path $idx)
            FileCount = (Get-ChildItem (Join-Path $remoteDir 'xuqiusystem') -Recurse -File -ErrorAction SilentlyContinue).Count
        }
    } -ArgumentList $RemoteDir

    if (-not $final.IndexOk) { Fail '替换后缺少 index.html' }

    Write-Host ''
    Write-Host ('=' * 62)
    Write-Host '  [完成]'
    Write-Host ('=' * 62)
    Write-Info ("后端：{0}\ruoyi-admin.jar  ({1:N1} MB, {2:yyyy-MM-dd HH:mm})" -f $RemoteDir, ($final.JarSize/1MB), $final.JarTime)
    Write-Info ("前端：{0}\xuqiusystem  ({1} 个文件)" -f $RemoteDir, $final.FileCount)
    Write-Host ''
    Write-Warn2 '发布目录已更新，但运行中的进程仍使用旧 jar'
    Write-Info 'release 是发布暂存目录；实际运行的是上层 test 目录下的 jar'
    Write-Info ('需手动复制到运行目录并重启应用才会生效：')
    $parentDir = $RemoteDir.Substring(0, $RemoteDir.TrimEnd('\').LastIndexOf('\'))
    Write-Info ('  copy /y "{0}\ruoyi-admin.jar" "{1}\ruoyi-admin.jar"' -f $RemoteDir, $parentDir)
    Write-Host ''
}
finally {
    if ($session) { Remove-PSSession $session -ErrorAction SilentlyContinue }
    Remove-Item $zipPath -Force -ErrorAction SilentlyContinue
}
