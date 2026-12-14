# SGAA 校友会网站 · 一期正式工程（sgaa-app）

> **本文档负责**：本仓库的目录结构、本地启动、构建与部署方式，以及文档索引。
> **不负责**：功能需求（见原型仓库 `sgaa/SPEC.md`、`sgaa/PHASE1_REQUIREMENTS.md`）、协作规则（见 [`AGENTS.md`](AGENTS.md)）。

原型与需求文档在原型仓库 `D:\code\sgaa`（下文写作 `sgaa/`），只作参考，不在本仓库修改。开工前先读 [`AGENTS.md`](AGENTS.md) 第 0 节。

## 目录结构

| 目录 | 内容 | 技术栈 |
| :--- | :--- | :--- |
| [`server/`](server) | 后端接口，承担全部权限与内容校验 | JDK 21、Spring Boot 4.2、MyBatis-Plus 3.5.18、MySQL 8、Redis、Flyway |
| [`web/`](web) | 会员网站，手机优先，挂在站点根路径 `/` | Vue 3、Vite 8、TypeScript、Vue Router、Pinia、Vant 4 |
| [`admin/`](admin) | 管理后台，桌面优先，挂在 `/admin/` | Vue 3、Vite 8、TypeScript、Vue Router、Pinia、Element Plus |
| [`docs/`](docs) | 工程文档：数据库设计等 | Markdown |
| [`deploy/`](deploy) | 部署相关：Docker Compose 编排（MySQL、Redis）、Nginx 配置，后续加入后端容器与备份脚本 | Docker Compose、Nginx |

### 路由

Nginx 按路径路由，配置见 [`deploy/nginx/sgaa.conf`](deploy/nginx/sgaa.conf)：

| 路径 | 去向 |
| :--- | :--- |
| `/` | 会员网站 `web/dist`，未命中的路径回落到 `index.html` |
| `/admin/` | 管理后台 `admin/dist`，未命中的路径回落到 `/admin/index.html` |
| `/api/` | 后端 `127.0.0.1:8080`，后端 `context-path` 为 `/api`，原样转发 |
| `/uploads/` | 开发期本地图片（正式环境图片在 COS） |

两个前端都用 history 模式（真实路径），因为微信分享和 JS-SDK 签名需要不带 `#` 的地址。

### 登录态

双令牌（一期计划“选型 · 登录态”，已确认）：

* **access JWT**：15 分钟，前端只放内存、随 `Authorization` 请求头发送；令牌里只有账号 id，权限每次请求现查，后台改角色、停用账号立即生效。
* **refresh token**：放在 `HttpOnly + SameSite=Strict` 的 Cookie 里（正式环境加 `Secure`），每次刷新都换新令牌；库里只存哈希。旧令牌超过 30 秒后再被使用，判定为被盗，该账号所有设备都要重新登录（30 秒内的重复使用是同一浏览器多个标签页同时刷新，不算）。
* **前台与后台完全分开**：不同的签名密钥、不同的 Cookie（`sgaa_rt` 路径 `/api/auth`，`sgaa_admin_rt` 路径 `/api/admin/auth`），令牌不能混用。

前端的处理在 `web/src/api/http.ts` 与 `admin/src/api/http.ts`：收到 401 自动刷新一次再重试。前台、后台和网站同源，Cookie 不需要跨域设置。登录前要过拼图滑块安全验证（点“登录”后弹窗，前后台与获取邮箱验证码共用 `components/SliderCaptcha.vue`，后端 `auth.captcha.CaptchaService`），同一登录名 15 分钟内失败 5 次锁定 15 分钟。

**首个后台账号**：库里不预置任何后台账号。第一次启动时设置 `SGAA_INIT_ADMIN_USERNAME`、`SGAA_INIT_ADMIN_PASSWORD`，后端会创建超级管理员，首次登录必须改密；之后这两个变量可以删掉。

## 本地开发

需要：JDK 21、Maven 3.9+、Node.js 22+，以及能 SSH 登录测试服务器。MySQL 8.4 和 Redis 8 跑在测试服务器上：默认用 Docker，也可以直接安装（运维备用），两种方式对后端等价。

### 1. 后端

本机不装 MySQL 和 Redis，开发时经 SSH 隧道连接测试服务器上的 `sgaa_dev` 库与 Redis 1 号库。服务器安装与隧道命令见 [`deploy/README.md`](deploy/README.md)。

```powershell
# 窗口一：保持隧道
ssh -N -L 3306:127.0.0.1:3306 -L 6379:127.0.0.1:6379 <用户>@<服务器IP>

# 窗口二：启动后端（默认 profile 为 dev，启动时 Flyway 自动建表）
cd server
$env:DB_PASSWORD="<sgaa_dev 密码>"; $env:REDIS_PASSWORD="<Redis 密码>"; mvn spring-boot:run
```

启动后访问 <http://localhost:8080/api/health>。

`sgaa_dev` 库里还没有后台账号时，第一次启动加上首个超级管理员（登录名、密码自己定，密码 8 位以上含字母和数字；首次登录后会要求改密）：

```powershell
$env:SGAA_INIT_ADMIN_USERNAME="<登录名>"; $env:SGAA_INIT_ADMIN_PASSWORD="<初始密码>"
```

账号建好后这两个变量就不再起作用，可以关掉窗口重新开一个。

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
npm install
npm run dev      # http://localhost:5173 ，/api 代理到 8080
```

### 3. 管理后台

```bash
cd admin
npm install
npm run dev      # http://localhost:5174/admin/ ，/api 代理到 8080
```

## 配置与环境

两套环境只换配置不换代码（`sgaa/PHASE1_REQUIREMENTS.md` 4.4 节）。

| Profile | 用途 | 配置文件 |
| :--- | :--- | :--- |
| `dev` | 本机开发、个人测试服务器（公网 IP、微信测试号、图片存本地） | `server/src/main/resources/application-dev.yml` |
| `prod` | 单位正式服务器（备案域名、HTTPS、正式服务号、图片存 COS） | `server/src/main/resources/application-prod.yml` |

通过环境变量 `SPRING_PROFILES_ACTIVE` 切换。密钥、数据库密码、微信 AppSecret 等只从环境变量读取，仓库中不保存任何真实值。主要环境变量：

| 变量 | 说明 |
| :--- | :--- |
| `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` | MySQL 连接；dev 默认连 `sgaa_dev` |
| `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`、`REDIS_DATABASE` | Redis 连接；dev 默认 1 号库，测试站点和正式环境用 0 号库 |
| `SGAA_JWT_SECRET`、`SGAA_ADMIN_JWT_SECRET` | 前台、后台的 access JWT 签名密钥，各至少 32 字节随机串（`openssl rand -base64 48`），两者不能相同，测试与正式环境也不同。本机开发可以不设，启动时临时生成并告警；正式环境不设无法启动 |
| `SGAA_WECHAT_SIMULATE` | 仅本机开发：设为 `true` 时开放 `/api/dev/wechat-ticket`，模拟扫码拿到一个虚构的微信身份，在微信测试号接通前联调“关联微信”。认证申请不需要它。测试服务器对外开放时不要打开 |
| `SGAA_INIT_ADMIN_USERNAME`、`SGAA_INIT_ADMIN_PASSWORD` | 首个超级管理员，只在还没有任何后台账号时生效。登录名 4–32 位、字母开头；密码 8–64 位、含字母和数字 |
| `MAIL_HOST`、`MAIL_PORT`、`MAIL_SSL` | 发信用的 SMTP 服务器（邮箱验证码）。端口默认 465、默认走 SSL（QQ、163、腾讯云邮件推送都是这样）。开发测试期用个人邮箱，上线前换单位邮箱或腾讯云邮件推送；正式环境不设 `MAIL_HOST` 无法启动 |
| `MAIL_USERNAME`、`MAIL_PASSWORD` | SMTP 登录账号与密码。个人邮箱填邮箱地址和**授权码**（不是邮箱登录密码）；授权码等同密码，只放环境变量 |
| `MAIL_FROM`、`MAIL_FROM_NAME` | 发件地址与发件人显示名，默认取 `MAIL_USERNAME` 和“SGAA 校友会”。个人邮箱要求发件地址与登录账号一致，一般不用设 |
| `SGAA_COOKIE_SECURE` | 仅测试环境：refresh Cookie 是否带 `Secure`，默认 `false`（测试服务器只有 http）；测试环境换上 HTTPS 后改为 `true` |
| `SGAA_PUBLIC_BASE_URL` | 站点对外地址（测试环境为 `http://<公网IP>`） |
| `SGAA_UPLOAD_DIR`、`SGAA_UPLOAD_URL_PREFIX` | 开发期本地图片目录与访问前缀 |
| `SGAA_SECRET_KEY` | 加密数据库里的密钥类配置（微信 AppSecret、Token、EncodingAESKey）的主密钥：32 字节随机数的 Base64，用 `openssl rand -base64 32` 生成，测试与正式环境不同。丢了就解不开已保存的密钥，要到后台重新填写；正式环境不设无法启动。微信公众号参数本身存数据库，在后台「系统管理 → 微信配置」里填，不用环境变量 |
| `SGAA_LOG_FILE` | 仅正式环境：日志文件路径，默认 `/var/log/sgaa/server.log`；按天切分、保留 30 天。其他环境只输出到控制台，需要文件时设置 `LOGGING_FILE_NAME` |
| `COS_REGION`、`COS_BUCKET`、`COS_SECRET_ID`、`COS_SECRET_KEY`、`COS_PUBLIC_URL_PREFIX` | 正式环境对象存储 |

## 构建与部署

```bash
mvn -f server/pom.xml package          # server/target/sgaa-server-*.jar
npm --prefix web run build             # web/dist
npm --prefix admin run build           # admin/dist
```

服务器上的目录约定：`web/dist/*` 拷到 `/srv/sgaa/web/`，`admin/dist/*` 拷到 `/srv/sgaa/admin/`，后端 jar 由 systemd 以 `SPRING_PROFILES_ACTIVE=dev`（或 `prod`）运行在 `127.0.0.1:8080`，Nginx 加载 `deploy/nginx/sgaa.conf`。MySQL 与 Redis 用 `deploy/docker-compose.yml` 编排。服务器安装步骤见 [`deploy/README.md`](deploy/README.md) 第 8 节；之后每次发布在本机执行 `.\deploy\app\publish.ps1 -Server root@<服务器IP>`，构建、上传、重启一步完成。

## 文档索引

| 文档 | 负责的内容 | 什么时候读 |
| :--- | :--- | :--- |
| [`AGENTS.md`](AGENTS.md) | 协作规则、安全与业务底线、交付前检查 | 每次开工 |
| `README.md`（本文） | 目录结构、本地开发、配置与部署 | 第一次拉取代码时 |
| [`deploy/README.md`](deploy/README.md) | 测试服务器安装 MySQL、Redis（Docker 或直接安装）；本机经 SSH 隧道连接；后端与 Nginx 的部署和发布（第 8 节） | 第一次搭环境、发布时 |
| [`docs/database.md`](docs/database.md) | 数据库设计约定、表关系、设计决定记录；逐列定义见 Flyway 脚本 | 写任何涉及数据的代码之前 |
| [`server/src/main/resources/db/migration/README.md`](server/src/main/resources/db/migration/README.md) | Flyway 脚本命名与修改规则 | 改表结构之前 |
| `sgaa/SPEC.md` | 功能基线：角色、权限矩阵、页面清单、功能模块、原型数据模型 | 实现任何功能之前 |
| `sgaa/PHASE1_REQUIREMENTS.md` | 一期需求：范围、微信对接、登录与账号、通知、环境与迁移、备案 | 实现任何功能之前，与 `SPEC.md` 冲突时以它为准 |
| `sgaa/DESIGN.md` | 设计变量、排版标尺、组件约定、视觉底线 | 写任何界面之前 |
| `sgaa/design/mobile/README.md` | 手机端版面规范（导航、触控、安全区、状态页），设计稿是同目录 `index.html` | 写 `web/` 页面之前 |
| `sgaa/WALKTHROUGH.md` | 功能走查清单，可当验收用例 | 自测与验收时 |
| [一期开发与上线计划](https://claude.ai/artifact/9RRdLCMmbTbRqajsxheWdP) | 技术选型、模块划分、里程碑、上线检查清单 | 排期与验收时 |
