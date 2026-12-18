# SGAA 校友会网站 · 一期正式工程（sgaa-app）

> **本文档负责**：本仓库的目录结构、本地启动、构建与部署方式，以及文档索引。
> **不负责**：功能需求（见[功能基线](docs/spec/SPEC.md)、[一期需求](docs/spec/PHASE1_REQUIREMENTS.md)）、协作规则（见 [`AGENTS.md`](AGENTS.md)）。

开工先读 [AGENTS.md](AGENTS.md) 第 0 节。需求、设计与走查已在 [docs/spec/](docs/spec/) 内，当前视觉以 [方向 A](docs/spec/DESIGN.md) 为准。

## 目录结构

| 目录 | 内容 | 技术栈 |
| :--- | :--- | :--- |
| [`server/`](server) | 后端接口，承担全部权限与内容校验 | JDK 21、Spring Boot 4.2、MyBatis-Plus 3.5.18、MySQL 8、Redis、Flyway |
| [`web/`](web) | 会员网站，手机优先，挂在站点根路径 `/` | Vue 3、Vite 8、TypeScript、Vue Router、Pinia、Vant 4 |
| [`admin/`](admin) | 管理后台，桌面优先，挂在 `/admin/` | Vue 3、Vite 8、TypeScript、Vue Router、Pinia、Element Plus |
| [`docs/`](docs) | 需求与设计、任务单、数据库设计 | Markdown |
| [`deploy/`](deploy) | MySQL 与 Redis 编排、后端发布、HTTPS、备份恢复与隔离演练 | Docker Compose、systemd、Nginx、Bash |

### 路由

Nginx 的[测试站点](deploy/nginx/sgaa.conf)与[正式 HTTPS 模板](deploy/nginx/sgaa-https.conf.template)共用[路由配置](deploy/nginx/sgaa-routes.inc)。

| 路径 | 去向 |
| :--- | :--- |
| `/` | 会员网站 `web/dist`，未命中的路径回落到 `index.html` |
| `/admin/` | 管理后台 `admin/dist`，未命中的路径回落到 `/admin/index.html` |
| `/api/` | 后端 `127.0.0.1:8080`，后端 `context-path` 为 `/api`，原样转发 |
| `/uploads/` | 测试期未有备案域名时由 Nginx 提供本地图片，最终各环境均用 COS |

两个前端都用 history 模式（真实路径），因为微信分享和 JS-SDK 签名需要不带 `#` 的地址。

### 登录态

双令牌的职责如下。

* **access JWT**：15 分钟，前端只放内存、随 `Authorization` 请求头发送；令牌里只有账号 id，权限每次请求现查，后台改角色、停用账号立即生效。
* **refresh token**：放在 `HttpOnly + SameSite=Strict` 的 Cookie 里（正式环境加 `Secure`），每次刷新都换新令牌；库里只存哈希。旧令牌超过 30 秒后再被使用，判定为被盗，该账号所有设备都要重新登录（30 秒内的重复使用是同一浏览器多个标签页同时刷新，不算）。
* **前台与后台完全分开**：不同的签名密钥、不同的 Cookie（`sgaa_rt` 路径 `/api/auth`，`sgaa_admin_rt` 路径 `/api/admin/auth`），令牌不能混用。

前端的处理在 `web/src/api/http.ts` 与 `admin/src/api/http.ts`：收到 401 自动刷新一次再重试。前台、后台和网站同源，Cookie 不需要跨域设置。登录前要过拼图滑块安全验证（点“登录”后弹窗，前后台与获取邮箱验证码共用 `components/SliderCaptcha.vue`，后端 `auth.captcha.CaptchaService`），同一登录名 15 分钟内失败 5 次锁定 15 分钟。

**首个后台账号**：库里不预置任何后台账号。第一次启动时设置 `SGAA_INIT_ADMIN_USERNAME`、`SGAA_INIT_ADMIN_PASSWORD`，后端会创建超级管理员，首次登录必须改密；之后这两个变量可以删掉。

## 本地开发

需要 JDK 21、Maven 3.9+ 和 Node.js 22.12+。本机独立开发使用 Docker Compose v2，不需要服务器账号。已有测试服务器时也可以按 [部署说明第 6 节](deploy/README.md) 使用 SSH 隧道，两种方式不能同时占用相同端口。

### 1. 后端

在仓库根目录使用 PowerShell。先复制 [环境变量样例](.env.example)，如已有 `.env` 则保留原文件。每个必填项单独生成，勿共用密码或密钥。

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

填写 `.env` 中的六个必填值。`MYSQL_ROOT_PASSWORD`、`DB_PASSWORD`、`REDIS_PASSWORD` 各用一次 `openssl rand -hex 24`，两个 JWT 密钥各用一次 `openssl rand -base64 48`，`SGAA_SECRET_KEY` 用 `openssl rand -base64 32`。若需后台账号，首次启动前一并填好首个管理员的两个变量。此文件只供本机使用，不提交。

Compose 会自动读根目录的 `.env`。Maven 需要把同一组配置传给进程，以下命令适用于样例的单行 `KEY=value` 格式（不加引号，无行尾注释）。在新的 PowerShell 窗口中运行，避免继承其他环境的连接参数。

```powershell
Get-Content -Encoding UTF8 .env | ForEach-Object {
    if ($_ -match '^([A-Z][A-Z0-9_]*)=(.+)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
docker compose -f docker-compose.dev.yml up -d --wait
if ($LASTEXITCODE -ne 0) { throw '检查 .env、端口和容器健康状态' }
mvn -f server/pom.xml spring-boot:run
```

Flyway 启动时建表。访问 <http://localhost:8080/api/health>。开发环境只绑定本机的 3306 和 6379，数据库为 `sgaa_dev`、Redis 为 1 号库。MySQL 首次初始化时写入密码，已有卷的密码不会随 `.env` 自动变更。停止开发服务可执行 `docker compose -f docker-compose.dev.yml down`，保留 MySQL 数据卷。

**可选演示数据**。后端首次成功启动后，在根目录另开窗口执行下面的命令。脚本仅挂载到本机 MySQL，不在 Flyway 路径中。仅插入虚构文章、活动和全站通知，重复执行不覆盖同名记录，不生成登录凭据。正式环境禁用。

```powershell
docker compose -f docker-compose.dev.yml exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -u "$MYSQL_USER" "$MYSQL_DATABASE" < /demo.sql'
```

认证申请要验证邮箱，本机联调申请流程时还要配好发信邮箱（开发测试期用个人邮箱的 SMTP 授权码，变量见下文“配置与环境”）。以 QQ 邮箱为例，先在 QQ 邮箱网页版“设置 → 账号”里开启 SMTP 服务、生成授权码：

```powershell
$env:MAIL_HOST="smtp.qq.com"; $env:MAIL_USERNAME="<你的QQ邮箱>"; $env:MAIL_PASSWORD="<授权码>"
```

163 邮箱把 `MAIL_HOST` 换成 `smtp.163.com`，授权码在“设置 → POP3/SMTP/IMAP”里生成。不配这几个变量后端照常启动，只是申请页获取验证码时会提示“邮件服务未配置”。

#### Windows 下中文乱码

项目里的源码、SQL、配置、日志、数据库连接一律是 UTF-8。Windows 中文系统的控制台默认是 GBK（简体）或 Big5（繁体），两边不一致就会乱码，Big5 还会把简体字变成 `?`。`mvn` 与测试进程的输出已经在 `server/.mvn/jvm.config` 和 `server/pom.xml` 里固定为 UTF-8，本机还需要：

* IDEA：Settings → Editor → File Encodings 里 Global Encoding、Project Encoding、Properties Files 都选 UTF-8；Settings → Editor → General → Console 的 Default Encoding 选 UTF-8；运行后端的 Run Configuration 在 VM options 里加 `-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8`。
* PowerShell / cmd 窗口里跑 `mvn` 前先执行 `chcp 65001`，把窗口切到 UTF-8。
* Navicat 里表注释、中文数据显示成方块或问号：编辑连接 → 高级，取消勾选“使用 MySQL 字符集”，编码选“65001 (UTF-8)”，关闭连接后重新打开。数据库里存的本身是对的，可以在服务器上执行 `docker exec -it sgaa-mysql mysql -usgaa_dev -p --default-character-set=utf8mb4 sgaa_dev -e "SELECT name FROM sys_role"` 核对。

### 2. 会员网站

```bash
cd web
npm ci
npm run dev      # http://localhost:5173 ，/api 代理到 8080
```

### 3. 管理后台

```bash
cd admin
npm ci
npm run dev      # http://localhost:5174/admin/ ，/api 代理到 8080
```

## 配置与环境

本机开发与两套部署环境共用代码（[一期需求](docs/spec/PHASE1_REQUIREMENTS.md) 4.4 节）。

| Profile | 用途 | 配置文件 |
| :--- | :--- | :--- |
| `dev` | 本机开发 | `server/src/main/resources/application-dev.yml` |
| `staging` | 个人测试服务器（公网 IP、微信测试号、备案域名就绪前暂用本地图片） | `server/src/main/resources/application-staging.yml` |
| `prod` | 单位正式服务器（备案域名、HTTPS、正式服务号、图片存 COS） | `server/src/main/resources/application-prod.yml` |

通过 `SPRING_PROFILES_ACTIVE` 或 `--spring.profiles.active` 显式选择一个环境。命令行优先。Spring 实际激活的环境为空、未知或多选时，在连接数据库前终止启动。密钥只从环境变量读取。正式环境额外检查 `MAIL_PASSWORD`、`COS_SECRET_ID`、`COS_SECRET_KEY`。各环境默认 INFO，不输出 SQL 与参数。公众号参数由后台维护，见 [数据库设计](docs/database.md) 4.7 节。微信关联可选，会员认证依据网站账号和审核状态。

| 变量 | 说明 |
| :--- | :--- |
| `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` | MySQL 连接；dev 默认连 `sgaa_dev` |
| `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`、`REDIS_DATABASE` | Redis 连接；dev 默认 1 号库，测试站点和正式环境用 0 号库 |
| `SGAA_JWT_SECRET`、`SGAA_ADMIN_JWT_SECRET` | 前台、后台的 access JWT 签名密钥，各至少 32 字节随机串（`openssl rand -base64 48`），两者不能相同，测试与正式环境也不同。所有环境均须设置 |
| `SGAA_WECHAT_SIMULATE` | 仅本机开发：设为 `true` 时开放 `/api/dev/wechat-ticket`，模拟扫码拿到一个虚构的微信身份，在微信测试号接通前联调“关联微信”。认证申请不需要它。测试服务器对外开放时不要打开 |
| `SGAA_INIT_ADMIN_USERNAME`、`SGAA_INIT_ADMIN_PASSWORD` | 首个超级管理员，只在还没有任何后台账号时生效。登录名 4–32 位、字母开头；密码 8–64 位、含字母和数字 |
| `MAIL_HOST`、`MAIL_PORT`、`MAIL_SSL` | 发信用的 SMTP 服务器（邮箱验证码）。端口默认 465、默认走 SSL（QQ、163、腾讯云邮件推送都是这样）。开发测试期用个人邮箱，上线前换单位邮箱或腾讯云邮件推送；正式环境不设 `MAIL_HOST` 无法启动 |
| `MAIL_USERNAME`、`MAIL_PASSWORD` | SMTP 登录账号与密码。个人邮箱填邮箱地址和**授权码**（不是邮箱登录密码）；授权码等同密码，只放环境变量 |
| `MAIL_FROM`、`MAIL_FROM_NAME` | 发件地址与发件人显示名，默认取 `MAIL_USERNAME` 和“SGAA 校友会”。个人邮箱要求发件地址与登录账号一致，一般不用设 |
| `SGAA_COOKIE_SECURE` | `dev`、`staging` 的 refresh Cookie 默认带 `Secure`。仅为 HTTP 联调显式设为 `false`，模板中已注明。`prod` 强制开启 |
| `SGAA_PUBLIC_BASE_URL` | 站点对外地址（测试环境为 `http://<公网IP>`） |
| `SGAA_UPLOAD_DIR`、`SGAA_UPLOAD_URL_PREFIX` | 开发期本地图片目录与访问前缀 |
| `SGAA_SECRET_KEY` | 加密数据库里的密钥类配置（微信 AppSecret、Token、EncodingAESKey）的主密钥：32 字节随机数的 Base64，用 `openssl rand -base64 32` 生成，测试与正式环境不同。丢了就解不开已保存的密钥，要到后台重新填写；所有环境均须设置。公众号参数在后台「系统管理 → 微信配置」里填 |
| `SGAA_LOG_FILE` | 仅正式环境：日志文件路径，默认 `/var/log/sgaa/server.log`；按天切分、保留 30 天。其他环境只输出到控制台，需要文件时设置 `LOGGING_FILE_NAME` |
| `COS_REGION`、`COS_BUCKET`、`COS_SECRET_ID`、`COS_SECRET_KEY`、`COS_PUBLIC_URL_PREFIX` | 正式站点图片桶的地域、含 APPID 的桶名、独立凭据和 HTTPS 访问前缀。备份桶另配，见部署说明第 11 节 |

## 验证

```bash
mvn -f server/pom.xml test
npm --prefix web run type-check
npm --prefix admin run type-check
```

[GitHub Actions](.github/workflows/ci.yml) 在 PR 和主分支推送时跑后端测试、两端 `npm ci` 与构建（含类型检查），并连接独立的 MySQL、Redis 容器启动后端，检查健康接口、Flyway 迁移历史与演示数据重复导入。单元测试无需启动数据库。部署检查包括 ShellCheck、Pebble 签发与续期、MinIO 加密备份及隔离恢复，复现命令和验证边界见[部署说明](deploy/README.md)第 12.4 节。

## 构建与部署

```bash
mvn -f server/pom.xml package          # server/target/sgaa-server-*.jar
npm --prefix web run build             # web/dist
npm --prefix admin run build           # admin/dist
```

`web/dist/*` 和 `admin/dist/*` 分别部署到 `/srv/sgaa/web/` 和 `/srv/sgaa/admin/`。后端 jar 由 systemd 管理，监听 `127.0.0.1:8080`。MySQL 与 Redis 使用 [Docker Compose](deploy/docker-compose.yml)。发布命令见[部署说明](deploy/README.md)第 8.7 节。

| 环境或操作 | 入口 | 部署说明 |
| --- | --- | --- |
| 测试站点 | `staging`、HTTP 80、[测试模板](deploy/app/sgaa-server.env.example) | 第 8 节 |
| 正式站点 | `prod`、HTTPS 443、[数据库模板](deploy/.env.prod.example)、[应用模板](deploy/app/sgaa-server.prod.env.example) | 第 9–10 节，含证书自动续期、备案接口与回退 |
| 每日备份与灾备 | [备份模板](deploy/ops/backup.env.example)、[定时器](deploy/ops/sgaa-backup.timer)、[恢复脚本](deploy/ops/sgaa-restore.sh) | 第 11–12 节，含真实 COS 上线前验证和隔离库恢复 |

## 文档索引

| 文档 | 负责的内容 | 什么时候读 |
| :--- | :--- | :--- |
| [`AGENTS.md`](AGENTS.md) | 协作规则、安全与业务底线、交付前检查 | 每次开工 |
| `README.md`（本文） | 目录结构、本地开发、配置与部署 | 第一次拉取代码时 |
| [`deploy/README.md`](deploy/README.md) | 安装、SSH 隧道、发布、正式 HTTPS 切换、每日备份和灾备恢复 | 搭环境、发布、演练与恢复时 |
| [`docs/database.md`](docs/database.md) | 数据库设计约定、表关系、设计决定记录；逐列定义见 Flyway 脚本 | 写任何涉及数据的代码之前 |
| [`server/src/main/resources/db/migration/README.md`](server/src/main/resources/db/migration/README.md) | Flyway 脚本命名与修改规则 | 改表结构之前 |
| [功能基线](docs/spec/SPEC.md) | 角色、权限矩阵、页面与功能模块、原型数据模型 | 实现功能前 |
| [一期需求](docs/spec/PHASE1_REQUIREMENTS.md) | 范围、登录与账号、通知、环境与迁移、备案。与功能基线冲突时优先 | 实现功能前 |
| [方向 A](docs/spec/DESIGN.md) | 唯一视觉基准，含等高线与四处毛玻璃 | 写界面前 |
| [手机端版面](docs/spec/design/mobile/README.md) | 导航、触控、安全区与状态页 | 写会员端页面前 |
| [微信测试号](docs/spec/WECHAT_TEST.md) | 配置、联调步骤与验收 | 联调微信时 |
| [走查清单](docs/spec/WALKTHROUGH.md)、[原型演示串讲](docs/spec/DEMO_SCRIPT.md) | 原型场景与正式验收差异 | 自测与演示 |
| [任务单模板](docs/plan/TASK_TEMPLATE.md)、[PR 模板](.github/pull_request_template.md) | 单步范围、验收标准、测试方式与截图 | 开工及交付 |

### 一期任务单

按 [任务单模板](docs/plan/TASK_TEMPLATE.md) 的方式指定步骤。编号来自 2026-12-17 交接方案第 2.4 节。第 0 步为开工准备。

| 任务单 | 前置工作 |
| --- | --- |
| [01 · 审查问题修复](docs/plan/01-review-fixes.md) | 第 0 步开工准备 |
| [02 · 设计变量与基础组件](docs/plan/02-design-foundations.md) | 第 0 步开工准备 |
| [03 · 图片上传与存储](docs/plan/03-image-storage.md) | 第 0 步开工准备 |
| [04 · 后台内容基础：分类、站点设置](docs/plan/04-site-settings.md) | 第 3 步 |
| [05 · 文章](docs/plan/05-articles.md) | 第 2、3、4 步 |
| [06 · 照片墙](docs/plan/06-photos.md) | 第 2、3、4 步 |
| [07 · 活动](docs/plan/07-events.md) | 第 2、3、4 步 |
| [08 · 首页](docs/plan/08-home.md) | 第 5、6、7 步 |
| [09 · 留言板与评论治理](docs/plan/09-moderation.md) | 第 5 步 |
| [10 · 个人中心与品牌页、隐私政策页](docs/plan/10-personal-pages.md) | 第 7、9 步 |
| [11 · 找回密码（邮箱验证码）](docs/plan/11-password-recovery.md) | 第 1 步 |
| [12 · 微信登录与关联](docs/plan/12-wechat-login.md) | 第 1 步 |
| [13 · 微信分享与模板消息](docs/plan/13-wechat-sharing.md) | 第 5、7、12 步 |
| [14 · 个人信息合规](docs/plan/14-privacy.md) | 第 10 步 |
| [15 · 正式部署准备](docs/plan/15-production-readiness.md) | 第 3 步 |
| [16 · 整体验收与正式服务号联调](docs/plan/16-acceptance.md) | 第 01–15 步 |
