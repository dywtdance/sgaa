# 部署说明（deploy/README.md）

> **本文档负责**：测试服务器上 MySQL、Redis、后端与 Nginx 的安装、运行和发布，本机开发怎样连接测试服务器。
> **不负责**：环境变量的含义（见根目录 `README.md`“配置与环境”）、正式服务器迁移（M5 补充）。

## 1. 整体安排

仅需本机开发时，使用 [根目录快速开始](../README.md#本地开发) 和 `docker-compose.dev.yml`。本目录的编排、环境文件与根目录相互独立。服务器不加载本机演示 SQL。图片存储按 [一期需求](../docs/spec/PHASE1_REQUIREMENTS.md) 第 4.4 节执行。测试期没有备案域名时，Nginx 从 `/srv/sgaa/uploads/` 提供 `/uploads/`，切换 COS 并核验图片后再停用该路径。

本文的服务器是**测试环境**（也作演示环境），在开发者个人的腾讯云账号下，只放虚构数据。正式环境由客户单位的账号另开服务器、域名、备案和存储桶，与测试环境完全隔离，只共用代码（`docs/database.md` 第 7 节 2026-12-14），准备清单见第 9 节。

| 用途 | MySQL 库与账号 | Redis 库号 | 谁在用 |
| :--- | :--- | :--- | :--- |
| 本机开发 | `sgaa_dev` | 1 | 你在本机运行的后端，通过 SSH 隧道连接；可随时删库重建 |
| 测试站点 | `sgaa_test` | 0 | 部署在测试服务器上的后端，给校友会预览 |

两个库分开，是因为开发中改了迁移脚本要删库重跑，不能影响校友会正在看的测试站点。

**两种安装方式，对后端完全等价**：同样监听服务器的 `127.0.0.1:3306` 和 `127.0.0.1:6379`，同样的库、账号、字符集、时区、内存上限。换方式时后端配置一行都不用改。

| 方式 | 用在什么时候 | 共用的文件 |
| :--- | :--- | :--- |
| **A. Docker（默认）** | 平时使用；正式服务器也用同一套编排 | `docker-compose.yml`、`.env`、`mysql/conf.d/sgaa.cnf`、`mysql/init/01-create-databases.sh` |
| **B. 直接安装（运维备用）** | Docker 装不上、镜像拉不下来、需要排查 Docker 本身的问题时 | 同上，另加 `native/` 下两个文件 |

两种方式**不能同时运行**（会抢同一个端口），切换方法见第 5 节。

**安全**：MySQL 和 Redis 只监听服务器本机。腾讯云安全组**不开放 3306 和 6379**，只开 22、80（以后加 443）；SSH 改为只允许密钥登录（第 7 节）。

## 2. 公共准备（两种方式都要做，只做一次）

测试服务器是 **Debian 13（trixie）**，腾讯云默认用 root 登录，以下命令都以 root 执行；换成普通用户时在命令前加 `sudo`。

```bash
# 2.1 确认系统与资源
cat /etc/os-release        # 应为 Debian GNU/Linux 13 (trixie)
free -h && df -h /

# 2.2 基础工具与北京时间
apt update
apt install -y ca-certificates curl gnupg git openssl
timedatectl set-timezone Asia/Shanghai
date

# 2.3 交换分区 2G（free -h 里 Swap 已不为 0 就跳过）
fallocate -l 2G /swapfile && chmod 600 /swapfile
mkswap /swapfile && swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab
free -h

# 2.4 拉取部署文件，填写密码
mkdir -p /srv/sgaa
git clone --depth 1 https://github.com/dywtdance/sgaa.git /srv/sgaa/app
cd /srv/sgaa/app/deploy
cp .env.example .env && chmod 600 .env
for i in 1 2 3 4; do openssl rand -hex 24; done   # 生成 4 个密码，分别填进 .env
vi .env
```

以后仓库有更新，在 `/srv/sgaa/app` 下执行 `git pull` 即可。GitHub 拉不下来时，可以在 Windows 上用 `scp -r ./deploy root@<IP>:/srv/sgaa/app/` 直接拷过去。

**`.env` 里的 4 个密码另外保存一份**（比如密码管理器）。本机开发要用其中的 `SGAA_DEV_DB_PASSWORD` 和 `REDIS_PASSWORD`。

## 3. 方式 A：Docker（默认）

### 3.1 安装 Docker 并配置腾讯云镜像加速

Docker 官方源在国内不稳定，用清华镜像安装 Docker CE：

```bash
install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://mirrors.tuna.tsinghua.edu.cn/docker-ce/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://mirrors.tuna.tsinghua.edu.cn/docker-ce/linux/debian $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
  > /etc/apt/sources.list.d/docker.list
apt update
apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin

# 拉镜像走腾讯云内网加速
mkdir -p /etc/docker
printf '{\n  "registry-mirrors": ["https://mirror.ccs.tencentyun.com"]\n}\n' > /etc/docker/daemon.json
systemctl enable --now docker
systemctl restart docker

docker version && docker compose version
docker info | grep -A 2 "Registry Mirrors"   # 应出现 mirror.ccs.tencentyun.com
docker run --rm hello-world                  # 打印 Hello from Docker! 即安装成功
```

### 3.2 启动与检查

```bash
cd /srv/sgaa/app/deploy
docker compose up -d
docker compose ps                         # 两个服务都应为 healthy
docker exec -it sgaa-mysql mysql -uroot -p -e "SHOW DATABASES;"   # 应有 sgaa_dev、sgaa_test
docker exec -it sgaa-redis redis-cli ping # 应返回 PONG
```

首次启动时，`mysql/init/01-create-databases.sh` 会自动建好两个库和账号。

### 3.3 常用操作

| 操作 | 命令（在 `deploy/` 目录下） |
| :--- | :--- |
| 查看状态 | `docker compose ps` |
| 查看日志 | `docker compose logs -f mysql`（或 `redis`） |
| 重启 | `docker compose restart mysql` |
| 停止 / 启动 | `docker compose stop` / `docker compose up -d` |
| 进入 MySQL 命令行 | `docker exec -it sgaa-mysql mysql -uroot -p` |
| 查看内存占用 | `docker stats --no-stream` |

数据在 `deploy/data/mysql`（已被 `.gitignore` 排除）。`docker compose down` 只删容器不删数据；删掉 `data/mysql` 目录才会清空数据库。

## 4. 方式 B：直接安装（运维备用）

### 4.1 安装 MySQL 8.4 与 Redis 8

Debian 13 自带的软件源里 Redis 已是 8.x，可以直接装；**没有 MySQL**（Debian 只提供 MariaDB），要加 MySQL 官方源，用清华镜像：

```bash
# MySQL 8.4 LTS（MySQL 官方 APT 源的清华镜像）
curl -fsSL https://repo.mysql.com/RPM-GPG-KEY-mysql-2023 | gpg --dearmor -o /usr/share/keyrings/mysql.gpg
echo "deb [signed-by=/usr/share/keyrings/mysql.gpg] https://mirrors.tuna.tsinghua.edu.cn/mysql/apt/debian $(. /etc/os-release && echo "$VERSION_CODENAME") mysql-8.4 mysql-tools" \
  > /etc/apt/sources.list.d/mysql-community.list

apt update
apt install -y mysql-server redis-server redis-tools
# 安装 MySQL 时提示设置 root 密码：留空，root 改用本机套接字认证（之后以 root 执行 mysql 直接进入）

mysql --version && redis-server --version   # 应为 8.4.x 和 8.x
```

其他系统：Ubuntu 26.04 自带源已是 MySQL 8.4 和 Redis 8，直接 `apt install mysql-server redis-server`；Ubuntu 24.04 / 22.04 把上面 MySQL 源地址里的 `debian` 换成 `ubuntu`，并改用 Redis 官方源 `packages.redis.io` 安装 Redis 8。

### 4.2 MySQL：配置、内存上限、建库

```bash
cd /srv/sgaa/app/deploy

# 与 Docker 共用 sgaa.cnf；另加只监听本机的配置。zz- 前缀让它们最后加载、覆盖系统默认值
cp mysql/conf.d/sgaa.cnf     /etc/mysql/mysql.conf.d/zz-sgaa.cnf
cp native/mysql-bind.cnf     /etc/mysql/mysql.conf.d/zz-sgaa-native.cnf
chmod 644 /etc/mysql/mysql.conf.d/zz-sgaa*.cnf

# 内存上限（与 Docker 的 mem_limit 相同）
mkdir -p /etc/systemd/system/mysql.service.d
printf '[Service]\nMemoryMax=1200M\n' | tee /etc/systemd/system/mysql.service.d/sgaa.conf
systemctl daemon-reload
systemctl enable --now mysql
systemctl restart mysql

# 建库和账号（与 Docker 共用同一个脚本）
# 直接安装时 root 用本机套接字认证（mysql），所以把 MYSQL_ROOT_PASSWORD 置空再执行；
# .env 里的 MYSQL_ROOT_PASSWORD 只给 Docker 方式用
set -a; . ./.env; set +a
env MYSQL_ROOT_PASSWORD= bash mysql/init/01-create-databases.sh

# 检查
mysql -e "SHOW DATABASES; SELECT user, host FROM mysql.user WHERE user LIKE 'sgaa%'; SHOW VARIABLES LIKE 'character_set_server'; SELECT @@time_zone;"
ss -lntp | grep -E '3306|33060'      # 只应出现 127.0.0.1
```

### 4.3 Redis：配置与内存上限

```bash
cd /srv/sgaa/app/deploy
set -a; . ./.env; set +a

cp native/redis-sgaa.conf.example /etc/redis/sgaa.conf
sed -i "s/^requirepass .*/requirepass ${REDIS_PASSWORD}/" /etc/redis/sgaa.conf
chown redis:redis /etc/redis/sgaa.conf && chmod 640 /etc/redis/sgaa.conf
grep -q '^include /etc/redis/sgaa.conf' /etc/redis/redis.conf \
  || echo 'include /etc/redis/sgaa.conf' | tee -a /etc/redis/redis.conf

mkdir -p /etc/systemd/system/redis-server.service.d
printf '[Service]\nMemoryMax=320M\n' | tee /etc/systemd/system/redis-server.service.d/sgaa.conf
systemctl daemon-reload
systemctl enable --now redis-server
systemctl restart redis-server

# 检查
REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping                       # 应返回 PONG
REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli config get maxmemory-policy # 应为 allkeys-lru
ss -lntp | grep 6379                                            # 只应出现 127.0.0.1 和 ::1
```

### 4.4 常用操作

| 操作 | 命令 |
| :--- | :--- |
| 查看状态 | `systemctl status mysql` / `systemctl status redis-server` |
| 查看日志 | `journalctl -u mysql -f`；MySQL 错误日志 `/var/log/mysql/error.log` |
| 重启 | `systemctl restart mysql` / `systemctl restart redis-server` |
| 进入 MySQL 命令行 | `mysql`（以 root 执行，套接字认证，不需要密码） |
| 查看内存占用 | `systemctl status mysql redis-server`（Memory 一行） |

## 5. 两种方式互相切换

Redis 只有临时数据，不用迁移；MySQL 用导出导入。以 Docker 换成直接安装为例：

```bash
cd /srv/sgaa/app/deploy
# 1. 从 Docker 导出两个库
docker exec sgaa-mysql sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction --routines --triggers --databases sgaa_dev sgaa_test' > /srv/sgaa/switch-backup.sql
# 2. 停掉 Docker 的两个服务，释放端口
docker compose stop
# 3. 按第 4 节直接安装并建好账号，然后导入
mysql < /srv/sgaa/switch-backup.sql
```

反方向同理：用 `mysqldump ... --databases sgaa_dev sgaa_test` 导出，`systemctl disable --now mysql redis-server` 停掉，再 `docker compose up -d`，最后 `docker exec -i sgaa-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD"' < 备份文件` 导入。备份文件含会员数据，导入后删除。

## 6. 本机开发连接测试服务器（两种方式相同）

用 SSH 隧道把服务器的 3306、6379 映射到本机，数据在 SSH 加密通道里传输，不需要开放任何端口。

**每次开发前**，在 PowerShell 里开一个窗口运行，开发期间保持不关：

```powershell
ssh -N -L 3306:127.0.0.1:3306 -L 6379:127.0.0.1:6379 root@<服务器IP>
```

本机如果已经有程序占用 3306 或 6379，把左边的端口换掉（如 `-L 13306:127.0.0.1:3306`），并相应设置 `DB_URL`、`REDIS_PORT`。

然后启动后端。`application-dev.yml` 的默认值就是连 `127.0.0.1:3306/sgaa_dev` 和 Redis 1 号库，先按根目录 README 配好两把 JWT 密钥和 `SGAA_SECRET_KEY`，在同一窗口显式指定环境与隧道密码。

```powershell
Set-Location server
$env:SPRING_PROFILES_ACTIVE="dev"
$env:DB_PASSWORD="<SGAA_DEV_DB_PASSWORD>"; $env:REDIS_PASSWORD="<REDIS_PASSWORD>"; mvn spring-boot:run
```

IDEA 的数据库工具可以在数据源的 SSH/SSL 页签里直接配置隧道，不用另开窗口。

**重建开发库**（改了已执行过的迁移脚本时）：

```sql
DROP DATABASE sgaa_dev;
CREATE DATABASE sgaa_dev DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
```

`sgaa_dev` 账号有权限执行这两句。`sgaa_test` 上执行过的脚本不得修改（`server/src/main/resources/db/migration/README.md`）。

## 7. SSH 改为密钥登录

本机开发每次都要开 SSH 隧道，用密钥登录省去输密码，也更安全。**先确认密钥能登录，再关掉密码登录**，否则可能把自己锁在外面（锁住了可以用腾讯云控制台的 VNC 登录恢复）。

本机 PowerShell：生成密钥（已有 `id_ed25519` 可跳过），再把公钥追加到服务器：

```powershell
ssh-keygen -t ed25519
type $env:USERPROFILE\.ssh\id_ed25519.pub | ssh root@<服务器IP> "mkdir -p ~/.ssh && chmod 700 ~/.ssh && cat >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys"
ssh root@<服务器IP>    # 不再要求输入服务器密码，说明密钥生效
```

服务器：确认上一步成功后，关闭密码登录：

```bash
printf 'PasswordAuthentication no\nKbdInteractiveAuthentication no\nPermitRootLogin prohibit-password\n' > /etc/ssh/sshd_config.d/99-sgaa.conf
sshd -t && systemctl reload ssh
```

关闭后**不要断开当前窗口**，另开一个窗口用 `ssh root@<服务器IP>` 测试能登录，再关旧窗口。

## 8. 测试站点：后端与 Nginx

后端以 jar 直接运行，由 systemd 管理（开机自启、崩溃后自动重启）；Nginx 监听 80 端口，按路径分发到前端文件和后端（`deploy/nginx/sgaa.conf`）。微信测试号的接口配置要求公网 80 或 443 端口可访问，这一节做完就满足了。

| 位置 | 内容 | 属主与权限 |
| :--- | :--- | :--- |
| `/srv/sgaa/app` | 仓库（第 2.4 节 `git clone`），Nginx 配置、服务文件从这里取 | root |
| `/srv/sgaa/server/sgaa-server.jar` | 后端 | root，644 |
| `/srv/sgaa/web`、`/srv/sgaa/admin` | 会员网站、管理后台的构建结果；上一版保留为 `web.old`、`admin.old` | root，所有人可读 |
| `/srv/sgaa/uploads` | 本地图片目录（`SGAA_UPLOAD_DIR`）。图片改存 COS 后去掉，在那之前服务文件引用它，必须存在 | sgaa，755 |
| `/etc/sgaa/sgaa-server.env` | 后端的环境变量，含密码和密钥 | root，600 |
| `/var/log/sgaa/server.log` | 后端日志，按天切分、保留 30 天 | sgaa |

以下命令都在服务器上以 root 执行，第 8.7 节在本机执行。开始前先在服务器上 `cd /srv/sgaa/app && git pull`，拿到 `deploy/app/` 下的文件。

### 8.1 安装 Java 21 与 Nginx

Debian 13 自带的软件源里就有，不用另加源：

```bash
apt update
apt install -y openjdk-21-jre-headless nginx curl
java -version      # 应为 21.x
nginx -v
```

`headless` 版不带图形界面，后端生成拼图验证码用的绘图功能在里面，够用。

### 8.2 运行账号与目录

后端用专门的 `sgaa` 账号运行，不用 root；这个账号不能登录。

```bash
useradd --system --home-dir /srv/sgaa --shell /usr/sbin/nologin sgaa
mkdir -p /srv/sgaa/server /srv/sgaa/web /srv/sgaa/admin /srv/sgaa/uploads /var/log/sgaa /etc/sgaa
chown sgaa:sgaa /srv/sgaa/uploads /var/log/sgaa
chmod 755 /srv/sgaa/uploads
```

### 8.3 环境变量文件

新旧测试站点均使用 `SPRING_PROFILES_ACTIVE=staging`。已有站点先修改 `/etc/sgaa/sgaa-server.env` 中的环境名，保留原有密钥，核对 `sgaa_test`、Redis 0 号库与对外地址，再按第 9 节重启。仅在 HTTP 测试期设 `SGAA_COOKIE_SECURE=false`，启用 HTTPS 时删除该行。测试站点不注册本机扫码模拟接口。

```bash
cp /srv/sgaa/app/deploy/app/sgaa-server.env.example /etc/sgaa/sgaa-server.env
chmod 600 /etc/sgaa/sgaa-server.env
openssl rand -base64 48      # 执行两次，分别填 SGAA_JWT_SECRET、SGAA_ADMIN_JWT_SECRET
openssl rand -base64 32      # 填 SGAA_SECRET_KEY（加密数据库里的微信 AppSecret 等）
vi /etc/sgaa/sgaa-server.env
```

要填的项：

| 变量 | 填什么 |
| :--- | :--- |
| `DB_PASSWORD` | `deploy/.env` 里的 `SGAA_TEST_DB_PASSWORD` |
| `REDIS_PASSWORD` | `deploy/.env` 里的 `REDIS_PASSWORD` |
| `SGAA_JWT_SECRET`、`SGAA_ADMIN_JWT_SECRET` | 上面生成的两个随机串，两者不同，也不要和本机开发用的相同 |
| `SGAA_SECRET_KEY` | 上面 `openssl rand -base64 32` 的结果。丢了已保存的微信密钥就解不开，要到后台重新填写 |
| `SGAA_PUBLIC_BASE_URL` | `http://<公网IP>`，末尾不加斜杠 |
| `SGAA_INIT_ADMIN_USERNAME`、`SGAA_INIT_ADMIN_PASSWORD` | 测试站点的首个超级管理员；首次登录改密后删掉这两行（第 8.7 节） |
| `MAIL_USERNAME`、`MAIL_PASSWORD` | 发验证码的邮箱和授权码；不是 QQ 邮箱时一并改 `MAIL_HOST` |

其余项模板里已经按测试站点填好：连 `sgaa_test` 库和 Redis 0 号库、后端只监听 `127.0.0.1:8080`、日志级别 INFO、日志写 `/var/log/sgaa/server.log`、关闭微信扫码模拟。

这个文件里的密码和密钥另外存一份到密码管理器。改了它之后要 `systemctl restart sgaa-server` 才生效。

### 8.4 systemd 服务

```bash
cp /srv/sgaa/app/deploy/app/sgaa-server.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable sgaa-server     # 开机自启。jar 还没上传，先不启动，第 8.7 节发布时会启动
```

服务文件里限定了内存：Java 堆 640M、整个进程不超过 1100M（与 MySQL 的 1200M、Redis 的 320M 加起来，在 4G 服务器上留有余量）；并且只允许写上传目录和日志目录。

### 8.5 Nginx

```bash
# Debian 自带的默认站点占着 80 端口的“默认站点”位置，用 IP 访问时会显示它，先去掉
rm -f /etc/nginx/sites-enabled/default
# 直接链接仓库里的配置：以后 git pull 更新了配置，只需重新加载
ln -sf /srv/sgaa/app/deploy/nginx/sgaa.conf /etc/nginx/sites-enabled/sgaa.conf
nginx -t && systemctl reload nginx
```

`nginx -t` 应输出 `syntax is ok` 和 `test is successful`。此时打开 `http://<公网IP>/` 会是 404 或 500，因为前端还没上传，正常。

### 8.6 腾讯云放行 80 端口

在腾讯云控制台找到这台服务器的**安全组**（云服务器 CVM）或**防火墙**（轻量应用服务器），入站规则添加：协议 TCP、端口 80、来源 `0.0.0.0/0`、策略允许。

同时确认入站规则里**没有**放行 8080、3306、6379：后端、MySQL、Redis 都只给本机用。

### 8.7 发布

在本机 PowerShell 里执行，构建后端和两个前端并上传，然后重启后端（要求第 7 节的密钥登录已经配好）：

```powershell
# 从仓库根目录执行
.\deploy\app\publish.ps1 -Server root@<服务器IP>
```

| 参数 | 作用 |
| :--- | :--- |
| `-Only server`（或 `web`、`admin`） | 只发布其中一部分，比如只改了前端 |
| `-SkipTests` | 打包后端时跳过测试，刚在本机跑过 `mvn test` 时用 |

提示“无法加载，因为在此系统上禁止运行脚本”时，先执行一次 `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`。

脚本依次做的事（也可以照着手动做）：

1. `mvn package` 打出 `server/target/sgaa-server-*.jar`，`scp` 到服务器的 `sgaa-server.jar.new`，换名后 `systemctl restart sgaa-server`，等 `/api/health` 有响应（最多 60 秒）；
2. `npm run build` 构建会员网站，上传到 `/srv/sgaa/web.new`，传完后把旧的 `web` 改名为 `web.old`、`web.new` 改名为 `web`；
3. 管理后台同上，目录是 `/srv/sgaa/admin`。

**第一次发布后**：

1. 后端第一次启动时 Flyway 在 `sgaa_test` 里建表，并按 `SGAA_INIT_ADMIN_*` 建好首个超级管理员；
2. 浏览器打开 `http://<公网IP>/admin/`，用这个账号登录，按提示改密；
3. 回到服务器，从 `/etc/sgaa/sgaa-server.env` 删掉 `SGAA_INIT_ADMIN_USERNAME`、`SGAA_INIT_ADMIN_PASSWORD` 两行，`systemctl restart sgaa-server`。

### 8.8 检查

服务器上：

```bash
systemctl status sgaa-server --no-pager      # active (running)
curl -s http://127.0.0.1:8080/api/health     # 直连后端
curl -s http://127.0.0.1/api/health          # 经过 Nginx
ss -lntp | grep -E ':80 |:8080 '             # 8080 只应出现 127.0.0.1，80 是 0.0.0.0
```

本机浏览器：

* `http://<公网IP>/` 打开会员网站，`http://<公网IP>/admin/` 打开管理后台；
* 走一遍登录（拼图滑块）和认证申请里的获取邮箱验证码；
* 管理后台「系统管理 → 服务监控」能看到服务器 CPU、内存、磁盘，后端进程，以及 MySQL、Redis、邮件都是“正常”；
* 在服务器上 `grep 'ip=' /var/log/sgaa/server.log | tail -3`，访问日志里的 `ip=` 应是你本机的公网 IP，而不是 `127.0.0.1`。是 `127.0.0.1` 说明 Nginx 转发的真实 IP 没有生效，按 IP 的登录限流和发信限流会把所有人算成同一个人，要先排查。

### 8.9 常用操作

| 操作 | 命令 |
| :--- | :--- |
| 看后端日志 | `journalctl -u sgaa-server -f`，或 `tail -f /var/log/sgaa/server.log` |
| 看 Nginx 访问日志 | `tail -f /var/log/nginx/sgaa.access.log`；用户报错给出的追踪号在这里是 `rid=` |
| 重启 / 停止后端 | `systemctl restart sgaa-server` / `systemctl stop sgaa-server` |
| 改了环境变量 | 编辑 `/etc/sgaa/sgaa-server.env`，然后 `systemctl restart sgaa-server` |
| 更新 Nginx 配置 | `cd /srv/sgaa/app && git pull && nginx -t && systemctl reload nginx` |
| 前端退回上一版 | `cd /srv/sgaa && mv web web.bad && mv web.old web`（管理后台把 `web` 换成 `admin`） |
| 后端退回上一版 | 本机切到上一个提交，`publish.ps1 -Only server` 重新发布 |

后端日志同时写进 systemd 日志（`journalctl`）和 `/var/log/sgaa/server.log`：前者看启动失败最方便（比如数据库连不上），后者保留 30 天、方便按追踪号查。

## 9. 待补充

**正式上线前客户单位要准备的东西**（单位备案通常要一到几周，是上线的关键路径，建议与开发同时进行）：

* 客户单位实名认证的腾讯云账号，并在该账号下购买服务器（与测试服务器同规格的轻量应用服务器即可）
* 单位名下的域名与 ICP 单位备案；备案通过后办理公安联网备案（“是否提供互联网交互服务”选“是”），审核通过后 30 日内在网页底部挂上公安备案号；ICP 备案号也挂在网页底部并链接到工信部网站
* 单位主体、已认证的微信服务号；备案通过后才能配置网页授权域名与 JS 接口安全域名
* 该账号下的 COS 存储桶：站点图片一个、数据库备份一个（私有）；访问密钥用 CAM 子账号，只授权这两个桶
* 正式域名下的公司邮箱，用作验证码发信地址（如 `noreply@<正式域名>`）

其他：

* 按 [微信测试号联调步骤](../docs/spec/WECHAT_TEST.md) 设置接口地址、Token 和两个域名栏
* 数据库每日备份：加密后上传 COS，保留 30 天（M5）
* 正式服务器迁移手册、HTTPS 与正式域名（M5、M6）
