<#
.SYNOPSIS
  在本机构建并发布到测试服务器：后端 jar、会员网站、管理后台（deploy/README.md 第 8.7 节）。

.DESCRIPTION
  需要：本机能用 SSH 密钥免密登录服务器（deploy/README.md 第 7 节）；服务器已按第 8.1 至 8.6 节装好。
  前端先传到 web.new / admin.new，传完再换名，发布过程中网站不会出现缺文件的半成品；上一版保留为 web.old / admin.old。
  后端传完 jar 后重启服务，重启期间约 20 秒接口不可用。

.EXAMPLE
  .\deploy\app\publish.ps1 -Server root@<服务器IP>

.EXAMPLE
  .\deploy\app\publish.ps1 -Server root@<服务器IP> -Only server -SkipTests
#>
param(
    # SSH 登录目标，如 root@<服务器IP>；不要把真实 IP 写进仓库里的任何文件
    [Parameter(Mandatory = $true)][string]$Server,
    # 只发布其中一部分
    [ValidateSet('all', 'server', 'web', 'admin')][string]$Only = 'all',
    # 打包后端时跳过测试（本机刚跑过 mvn test 时用）
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
$Root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path

function Invoke-Native {
    param([string]$File, [string[]]$Arguments)
    Write-Host "> $File $($Arguments -join ' ')" -ForegroundColor DarkGray
    & $File @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "命令失败（退出码 $LASTEXITCODE）：$File"
    }
}

function Publish-Server {
    Write-Host '==> 后端：打包' -ForegroundColor Cyan
    $mvnArgs = @('-f', (Join-Path $Root 'server\pom.xml'), 'package')
    if ($SkipTests) { $mvnArgs += '-DskipTests' }
    Invoke-Native 'mvn' $mvnArgs
    $jar = Get-ChildItem (Join-Path $Root 'server\target') -Filter 'sgaa-server-*.jar' |
        Where-Object { $_.Extension -eq '.jar' } | Select-Object -First 1
    if (-not $jar) { throw '没有找到 server\target\sgaa-server-*.jar' }

    Write-Host '==> 后端：上传并重启' -ForegroundColor Cyan
    Invoke-Native 'scp' @($jar.FullName, "${Server}:/srv/sgaa/server/sgaa-server.jar.new")
    Invoke-Native 'ssh' @($Server, 'cd /srv/sgaa/server && chmod 644 sgaa-server.jar.new && mv -f sgaa-server.jar.new sgaa-server.jar && systemctl restart sgaa-server')
    Write-Host '    等待后端启动（最多 60 秒）'
    # 远程命令里只用英文、不用双引号：Windows PowerShell 5.1 传给 ssh 的参数里，双引号和中文都可能被弄乱
    Invoke-Native 'ssh' @($Server, 'for i in $(seq 1 30); do curl -fsS http://127.0.0.1:8080/api/health >/dev/null 2>&1 && echo backend is up && exit 0; sleep 2; done; echo backend did not start within 60s, see: journalctl -u sgaa-server -n 100 >&2; exit 1')
}

function Publish-Front {
    param([string]$Name)
    Write-Host "==> ${Name}：构建" -ForegroundColor Cyan
    $dir = Join-Path $Root $Name
    Invoke-Native 'npm' @('--prefix', $dir, 'run', 'build')
    $dist = Join-Path $dir 'dist'
    if (-not (Test-Path (Join-Path $dist 'index.html'))) { throw "构建结果里没有 index.html：$dist" }

    Write-Host "==> ${Name}：上传并切换" -ForegroundColor Cyan
    Invoke-Native 'ssh' @($Server, "rm -rf /srv/sgaa/$Name.new")
    # 目标目录不存在时，scp -r 会把 dist 目录本身复制成 $Name.new
    Invoke-Native 'scp' @('-r', '-q', $dist, "${Server}:/srv/sgaa/$Name.new")
    Invoke-Native 'ssh' @($Server, "cd /srv/sgaa && chmod -R a+rX $Name.new && rm -rf $Name.old && if [ -d $Name ]; then mv $Name $Name.old; fi && mv $Name.new $Name")
}

if ($Only -eq 'all' -or $Only -eq 'server') { Publish-Server }
if ($Only -eq 'all' -or $Only -eq 'web') { Publish-Front 'web' }
if ($Only -eq 'all' -or $Only -eq 'admin') { Publish-Front 'admin' }
Write-Host '==> 发布完成' -ForegroundColor Green
