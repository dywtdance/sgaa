# 部署说明（deploy/README.md）

> 本文说明测试服务器的安装、连接和发布，以及正式站点的 HTTPS 切换、每日备份与隔离恢复。应用环境变量见根目录 [README](../README.md#配置与环境)，正式验收见[第 16 步](../docs/plan/16-acceptance.md)。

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

新旧测试站点均使用 `SPRING_PROFILES_ACTIVE=staging`。已有站点先修改 `/etc/sgaa/sgaa-server.env` 中的环境名，保留原有密钥，核对 `sgaa_test`、Redis 0 号库与对外地址，再按第 8.9 节重启。仅在 HTTP 测试期设 `SGAA_COOKIE_SECURE=false`，启用 HTTPS 时删除该行。测试站点不注册本机扫码模拟接口。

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

## 9. 上线前准备清单

**正式上线前客户单位要准备的东西**（单位备案通常要一到几周，是上线的关键路径，建议与开发同时进行）：

* 客户单位实名认证的腾讯云账号，并在该账号下购买服务器（与测试服务器同规格的轻量应用服务器即可）
* 单位名下的域名与 ICP 单位备案；备案通过后办理公安联网备案（“是否提供互联网交互服务”选“是”），审核通过后 30 日内在网页底部挂上公安备案号；ICP 备案号也挂在网页底部并链接到工信部网站
* 单位主体、已认证的微信服务号；备案通过后才能配置网页授权域名与 JS 接口安全域名
* 该账号下的 COS 存储桶：站点图片一个、数据库备份一个（私有）；访问密钥用 CAM 子账号，只授权这两个桶
* 正式域名下的公司邮箱，用作验证码发信地址（如 `noreply@<正式域名>`）

测试号按[微信测试号联调步骤](../docs/spec/WECHAT_TEST.md)配置。正式环境另按以下章节准备。

## 10. 正式环境与 HTTPS 切换

本节供正式上线时执行。第 15 步只在隔离环境演练。服务器端命令用 root 在 Debian 13 上执行，示例域名和邮箱均为虚构值。上线条件和迁移范围见[一期需求](../docs/spec/PHASE1_REQUIREMENTS.md)第 4.4、5.1、5.3 节。

### 10.1 初始化与环境隔离

1. 在单位账号下准备独立服务器、空数据库和两个独立的桶。备案前保持站点内网可见，禁止公网通过域名或 IP 访问。按第 2、3.1、7、8.1、8.2 节准备系统、仓库、Docker、SSH 和服务账号。跳过第 2.4 节的测试配置、第 8.3、8.5、8.6 节。仓库使用经审查的发布版本。
2. 以下命令仅用于首次初始化。已有环境先备份配置，逐项比对模板，不覆盖密钥。文件由 root 持有，目录和文件分别限 700、600。

```bash
cd /srv/sgaa/app/deploy
install -d -m 700 /etc/sgaa
install -m 600 .env.prod.example .env
install -m 600 app/sgaa-server.prod.env.example /etc/sgaa/sgaa-server.env
install -m 600 ops/backup.env.example /etc/sgaa/backup.env
```

| 文件 | 配置与核对 |
| --- | --- |
| `deploy/.env` | 独立生成 MySQL root、`sgaa_prod`、`sgaa_backup` 和 Redis 的密码（分别用 `openssl rand -hex 24`）。dev、test 留空，检查当前 Shell 没有同名变量覆盖它们。 |
| `/etc/sgaa/sgaa-server.env` | 只选 `prod`，填正式库和 Redis 密码、两把不同的 JWT 密钥、独立的 `SGAA_SECRET_KEY`、正式邮箱、首个管理员和图片桶参数。`SGAA_PUBLIC_BASE_URL` 填正式 HTTPS 源站，不带末尾斜杠。Secure Cookie 强制开启。 |
| `/etc/sgaa/backup.env` | 只放备份账号、加密公钥路径、备份桶和上传凭据路径。按第 11 节完成，恢复私钥另存。 |

### 10.2 发布前检查

在 `deploy/` 执行 `docker compose config --quiet && docker compose up -d --wait`，按第 8.4 节安装服务。执行第 8.7 节的发布命令，首次启动由 Flyway 建表。正式环境不导入演示 SQL、测试图片或 Redis 数据。确认 `curl -fsS http://127.0.0.1:8080/api/health` 返回 `UP` 和 `prod`。按第 11–12 节验证备份和恢复。检查 `ss -lntp`，数据服务和后端只监听回环地址。

### 10.3 启用正式站点模板

备案通过后核对域名解析，确保 80 可供 HTTP-01 验证，443 在验证完成前仅供维护者访问。以下操作只适用于本站专用机器。先把现有站点链接和配置留存到 `sites-enabled` 以外，再停用默认站点和测试站点。两个模板引用相同的日志格式和变量，同时加载会冲突。

```bash
cd /srv/sgaa/app/deploy
DOMAIN=alumni.example.org
EMAIL=ops@example.org
bash nginx/render-https-conf.sh "$DOMAIN"
ln -sfn /etc/nginx/sites-available/sgaa-https.conf /etc/nginx/sites-enabled/sgaa.conf
```

确认 `sites-enabled` 只加载一份 SGAA 配置。首次签发时先执行下一节，由脚本生成临时证书后再检查 Nginx。已有有效证书时执行 `nginx -t && systemctl reload nginx`。以后更新模板需重新渲染再检查和重载。

### 10.4 签发与自动续期

在同一 root 会话安装已审核版本的 [acme.sh](https://github.com/acmesh-official/acme.sh)，保留每日 cron。演练使用 3.1.1，正式安装前复核版本。命令假定安装源目录尚不存在。

```bash
apt install -y cron
systemctl enable --now cron
git clone --depth 1 --branch 3.1.1 https://github.com/acmesh-official/acme.sh.git /opt/acme.sh-src
(cd /opt/acme.sh-src && ./acme.sh --install --accountemail "$EMAIL" --log)
bash nginx/acme-issue.sh "$DOMAIN" "$EMAIL"
crontab -l | grep acme.sh
nginx -t
```

脚本先以临时自签证书启动 443，再用 `/var/www/acme` 完成 HTTP-01，安装证书链与私钥到 `/etc/nginx/ssl/sgaa/`，登记 `nginx -t && systemctl reload nginx`。证书目录权限 700，私钥 600。续期检查由 cron 触发，脚本默认请求第 30 天续期。禁止在正式环境启用演练的 `HTTPS_INSECURE`、强制续期或跳过证书校验。

### 10.5 放行、监测与回退

```bash
bash nginx/cert-check.sh "$DOMAIN" 14
curl -sSI "http://$DOMAIN/articles/12?from=share"
curl -fsSI --http2 "https://$DOMAIN/"
curl -fsSI "https://$DOMAIN/admin/"
curl -fsSi "https://$DOMAIN/api/health"
curl -fsS "https://$DOMAIN/api/site/footer"
```

- 从维护端检查证书链和主机名，HTTP 返回 301 且保留路径与参数，HTTPS 返回 200。两端页面带 CSP、`nosniff` 和 `Strict-Transport-Security: max-age=31536000`，API 只有一条 HSTS。实测登录、验证码、上传、图片域名与静态资源，核对浏览器控制台无 CSP 拦截。首位管理员改密后移除两项初始化变量并重启服务。
- 核对首页底部备案号与跳转。`GET /api/site/footer` 允许游客读取 `icpNumber`、`icpLink`、`psbNumber`、`psbLink`，响应可缓存 5 分钟。编号为空时隐藏对应项。后台 `PUT /api/admin/site-settings/icp` 需 `site:setting` 权限，沿用 `site.icp`，省略公安字段保留原值，空串清空。当前管理页面仅录入 ICP。公安链接缺省时使用 `beian.mps.gov.cn` 的编号查询地址，备案通过后按平台下发的实际代码或链接替换。
- 验收后再放开 443，保留 80 供验证和跳转。正式服务号联调见[第 16 步](../docs/plan/16-acceptance.md)。每日监测 `cert-check.sh` 退出码，少于 14 天或握手失败时检查 cron、解析、验证路径、`~/.acme.sh/acme.sh.log` 和 Nginx 日志。
- 签发失败时保持公网隔离。已有站点恢复上一套有效配置、证书链和匹配的私钥，再 `nginx -t && systemctl reload nginx`。发布异常按第 8.9 节回退应用，先确认与当前库兼容。已启用 HSTS 的域名须保持 HTTPS，不能靠切回 HTTP 恢复访问。

## 11. 每日备份

### 11.1 独立私有桶与权限

创建专用私有桶，禁止匿名读写。对 `mysql/` 前缀启用 30 天过期删除，排除重叠的提前删除规则。如启用版本控制，还要独立核对历史版本的保留策略。备份、恢复和图片上传分别授权。

| 使用位置 | 最小授权范围 |
| --- | --- |
| 备份机 | 仅在 `mysql/*` 上允许 `cos:PutObject`，桶级允许 `cos:GetBucketLifecycle`。不授下载、删除、改策略权限。 |
| 隔离恢复机 | 按需临时授权目标对象的 `cos:GetObject`，演练结束撤销。 |
| 业务应用 | 只访问图片桶，不能访问备份桶。 |

`SGAA_BACKUP_COS_URL` 填 `https://<桶名>-<APPID>.cos.<地域>.myqcloud.com`，不带尾斜杠。`SGAA_BACKUP_COS_REGION` 与桶地域一致。上传和下载使用 curl 的 AWS SigV4。**待补充**　当前实测对象存储为 MinIO。上线前在授权的 COS 测试桶用虚构数据验证上传、读取生命周期、独立下载、越权拒绝与解密恢复。出现 403 时检查时钟、地域、桶域名、授权和签名，禁止改成公开访问。

### 11.2 加密与凭据

在独立的离线机器上生成 age 密钥，私钥存入密码管理器和离线介质。只将 `backup-recipients.txt` 复制到备份机。

```bash
umask 077
age-keygen -o backup-identity.txt
age-keygen -y backup-identity.txt > backup-recipients.txt
```

备份机安装 `apt install -y age curl gzip tar openssl python3`。将公钥放在 `/etc/sgaa/backup-recipients.txt`。首次用 `install -m 600 /dev/null /etc/sgaa/backup-cos.curlrc` 建空文件，用受控编辑器填入一行 `user = "SecretId:SecretKey"`，用实际上传凭据替换占位符。密钥禁止进入命令行、日志和仓库。配置由 Bash 直接读取，仅允许 root 修改。

### 11.3 核对数据库账号

初次创建数据库时，`mysql/init/01-create-databases.sh` 按 `SGAA_BACKUP_DB_PASSWORD` 建立本机备份账号。已有 Docker 环境需要补建时先在 `deploy/.env` 填入该项，确认当前环境及数据库无误，在维护窗口执行以下命令。不要删除数据目录。直接安装时按第 4.2 节的建库步骤重新执行。

```bash
cd /srv/sgaa/app/deploy
docker compose up -d --wait mysql
docker compose exec -T mysql bash /docker-entrypoint-initdb.d/01-create-databases.sh
docker exec -it sgaa-mysql mysql -uroot -p -e "SHOW GRANTS FOR 'sgaa_backup'@'localhost'"
```

检查授权仅限目标库的 `SELECT, SHOW VIEW, TRIGGER, LOCK TABLES`。重复运行不会重设已有账号密码。`/etc/sgaa/backup.env` 中源库选 `sgaa_prod`（隔离测试环境用 `sgaa_test`），密码与该账号一致。Docker 模式容器为 `sgaa-mysql`，直接安装留空。核对第 11.1 节的地址、前缀和保留天数。

### 11.4 验证与定时执行

```bash
cd /srv/sgaa/app/deploy
bash ops/sgaa-backup.sh check-retention
bash ops/sgaa-backup.sh run
cat /var/backups/sgaa/last-success
```

命令均成功后，使用独立恢复权限核对对象和第 12 节的恢复结果。确认恢复成功后启用定时任务。

```bash
install -m 644 ops/sgaa-backup.service ops/sgaa-backup.timer /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now sgaa-backup.timer
systemctl list-timers sgaa-backup.timer
journalctl -u sgaa-backup.service -n 30 --no-pager
```

定时器按服务器时区每天 03:30 触发，随机延迟最多 10 分钟，错过时开机补跑。备份依次执行一致性导出、gzip、统计行数、写入 SHA-256、age 加密和上传。成功后本地保留密文，按 `SGAA_BACKUP_LOCAL_KEEP_DAYS`（默认 7，按 `find -mtime +7` 清理）清旧文件。远端删除由桶执行。定时器只执行 `run`，策略变更后及定期另跑 `check-retention`。

### 11.5 失败处理

检查 `systemctl status sgaa-backup.service`、日志、可用磁盘和 `last-success`。建议接入告警，失败或超过 26 小时无成功记录时排查并用 `systemctl start sgaa-backup.service` 补跑。上传失败时当次密文不保留，保全上次成功副本。异常断电后排查备份目录中的残留临时明文。每次更换密钥后做一次第 12 节演练，保留旧私钥直至对应密文不再需要。

## 12. 灾备恢复与演练记录

### 12.1 选取恢复点

先暂停故障实例的写入并保留现场。依据最近一次成功日志、事故时间和对象清单，选取故障前可信的 `mysql/sgaa-<库名>-<时间>.tar.age`。每日快照不含后续写入、图片、Redis、配置或密钥。另行核对图片桶和 `SGAA_SECRET_KEY` 的保管记录。缺失主密钥时，数据库里的微信密文无法解开。

准备独立、无业务流量的 MySQL 8.4 和足够的临时磁盘空间。禁止把生产备份带入 CI、个人电脑或测试站。恢复机仅临时接收离线 age 私钥和独立的只读下载凭据，放在 `/run/sgaa-restore/`（目录 700、文件 600）。检查 Docker 上下文以及容器的挂载目录，确保它们与生产实例隔离。以下示例假设恢复容器名为 `sgaa-drill-mysql`，容器内有自己的 `MYSQL_ROOT_PASSWORD`。

### 12.2 从密文恢复到新库

在恢复机建立 root 专用的 `/run/sgaa-restore/restore.env`，仅填写下列字段，替换示例值。直接安装 MySQL 时将容器名留空，使用本机 root 套接字。

```dotenv
SGAA_BACKUP_DB=sgaa_prod
SGAA_BACKUP_MYSQL_CONTAINER=sgaa-drill-mysql
SGAA_BACKUP_COS_URL=https://bucket.example.org
SGAA_BACKUP_COS_REGION=ap-guangzhou
```

按第 11.2 节的格式写入 `download.curlrc`。在恢复机仓库根目录执行，输入已核对的对象键。若已有本地密文，用 `--file /受控目录/文件.tar.age` 替代 `--cos-key "$KEY"`，无需下载凭据。

```bash
R=/run/sgaa-restore
read -r -p '输入已核对的备份对象键 ' KEY
TARGET="sgaa_restore_$(date +%Y%m%d_%H%M%S)"
SGAA_RESTORE_COS_CREDENTIALS="$R/download.curlrc" \
  bash deploy/ops/sgaa-restore.sh --config "$R/restore.env" \
  --identity "$R/backup-identity.txt" --cos-key "$KEY" --target-db "$TARGET"
```

目标库名必须含 `restore` 或 `drill`，不能是源库。已存在时停止，重新选择新库名，常规演练不使用 `--replace`。恢复脚本校验 age 解密结果和压缩包 SHA-256，建库、导入，核对表数和每张表的行数。

### 12.3 验收、停止条件与清理

1. 要求退出码为 0，核对日志中的库名、快照时间、版本、表数及逐表明细。`counts.tsv` 在导出后统计，并发写入可能造成差异。遇到缺表、行数不符、解密或校验失败，保留隔离现场排查，禁止直接覆盖源库。
2. 抽查迁移历史、管理员权限、文章中文、图片引用与加密配置。恢复机禁止外发邮件或微信消息。真实灾难恢复须单独审批切换，记录写入缺口、停机时长、回退点，并验证新实例可再次备份。本步不执行切流。
3. 记录不含凭据和个人信息的结果。核对目标实例、隔离库名后清理演练库。无需人工抽查的自动演练可用 `--drop-after`（核对结束即删库，包括行数有差异时）。撤销临时下载权限，移除恢复机上的私钥副本、配置、下载凭据和临时数据。

### 12.4 隔离复现与实测耗时

[GitHub Actions #27](https://github.com/dywtdance/sgaa/actions/runs/50318816361) 在 2026-12-18 使用提交 `1dcc1fb` 运行。复现时在独立 Linux amd64 Docker 机器上使用虚构数据，按[CI](../.github/workflows/ci.yml) 的 `dev-stack` 准备 MySQL、Flyway 和演示数据，停止后端释放 8080，保持 Compose 环境变量有效。确保 80、443、8080、9000、14000 空闲。另需 Bash、Git、Python 3、curl、OpenSSL、age 和 ShellCheck。

```bash
shellcheck -S warning deploy/nginx/*.sh deploy/ops/*.sh deploy/drill/*.sh deploy/mysql/init/*.sh
DRILL_REPORT=/tmp/drill-https.md bash deploy/drill/https-drill.sh
DRILL_MYSQL_CONTAINER="$(docker compose -f docker-compose.dev.yml ps -q mysql)" \
  DRILL_REPORT=/tmp/drill-backup.md bash deploy/drill/backup-drill.sh
```

| 任务 | 实测结果 | 耗时 |
| --- | --- | --- |
| [HTTPS 与续期](https://github.com/dywtdance/sgaa/actions/runs/50318816361/job/155215897567) | Nginx 1.26、Pebble 和 acme.sh 3.1.1，HTTP-01、443、HSTS、CSP、重载、到期告警等 33 项通过 | 签发 9 秒，续期 7 秒，合计 26 秒 |
| [备份与恢复](https://github.com/dywtdance/sgaa/actions/runs/50318816361/job/155215898302) | MySQL 8.4、age、MinIO，密文 20,680 字节。33 张表共 188 行逐表一致，抽查 1 篇中文演示文章，已清理隔离库 | 备份 1 秒，下载至恢复核对完成 2 秒，含环境准备及独立复核共 14 秒 |

这里是小型虚构数据的脚本计时，未计入生产故障定位、基础设施重建或切换时间。CI 验证了生命周期配置和权限，未等待 30 天观察实际删除，也未连接真实 COS 或正式 CA。截图见[第 15 步任务单](../docs/plan/15-production-readiness.md)第 3 节。

外部资料与演练镜像来源（2026-12-18 核对）　[acme.sh](https://github.com/acmesh-official/acme.sh)、[Pebble 测试配置](https://github.com/letsencrypt/pebble/blob/main/test/config/pebble-config.json)、[MinIO 与 mc 社区镜像及固定摘要](https://github.com/Projekt-Manager-Org/minio-mirror)、[curl 签名参数](https://curl.se/docs/manpage.html#--aws-sigv4)、[COS 的 S3 兼容配置](https://cloud.tencent.com/document/product/436/41284)、[COS 生命周期查询](https://cloud.tencent.com/document/product/436/8278)。
