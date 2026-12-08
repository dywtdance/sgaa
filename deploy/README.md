# 部署说明（deploy/README.md）

> **本文档负责**：测试服务器上 MySQL、Redis（以及后续的 Nginx、后端）的安装与运行，本机开发怎样连接测试服务器。
> **不负责**：环境变量的含义（见根目录 `README.md`“配置与环境”）、正式服务器迁移（M5 补充）。

## 1. 整体安排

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

以后仓库有更新，在 `/srv/sgaa/app` 下执行 `git pull` 即可。GitHub 拉不下来时，可以在 Windows 上用 `scp -r D:\code\sgaa-app\deploy root@<IP>:/srv/sgaa/app/` 直接拷过去。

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

然后启动后端。`application-dev.yml` 的默认值就是连 `127.0.0.1:3306/sgaa_dev` 和 Redis 1 号库，只需传入两个密码：

```powershell
cd D:\code\sgaa-app\server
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

## 8. 待补充

* Nginx 与后端容器、测试站点的部署脚本（M0）
* 数据库每日备份：加密后上传 COS，保留 30 天（M5）
* 正式服务器迁移手册（M5）
