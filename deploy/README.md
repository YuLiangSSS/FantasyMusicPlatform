# 幻乐 Fantasy Music — 服务器部署说明

面向 **Linux 云服务器 + Docker** 的一次性部署。前端静态托管与后端微服务都在容器里跑，
对外只暴露一个 HTTP 端口（默认 80）。

```
浏览器 ──▶ Nginx(web)  ──/api、/uploads──▶ gateway:8080 ──▶ user:8081
              │                                            music:8082
              └── 直接返回 /usr/share/nginx/html（Vue 构建产物）  library:8083
                                                                    │
                                                        MySQL 8 + Redis（仅内网）
```

## 1. 服务器要求

| 项 | 建议 |
| --- | --- |
| 系统 | Ubuntu 22.04 / 24.04（或任意装得动 Docker 的发行版） |
| 配置 | **2 核 4GB 起步**；4 个 JVM + MySQL + Redis 约 3.5–4GB，2C2G 会 OOM |
| 磁盘 | 20GB 以上（镜像约 2.5GB + 数据） |
| 软件 | Docker 24+、Docker Compose v2（`docker compose version` 能出版本即可） |
| 网络 | 安全组放行 80（要 HTTPS 再加 443） |

安装 Docker（Ubuntu）：

```bash
sudo apt update
sudo apt install -y docker.io docker-compose-v2 git
sudo systemctl enable --now docker
sudo usermod -aG docker $USER   # 重新登录后免 sudo
```

## 2. 首次部署

```bash
# ① 拉代码
git clone https://codehub.devcloud.cn-north-4.huaweicloud.com/52e5edaccf374e95a7c480fff2bf0173/MusicPlatform.git
cd MusicPlatform

# ② 准备密钥
cp deploy/.env.example deploy/.env
sed -i "s|^MYSQL_ROOT_PASSWORD=.*|MYSQL_ROOT_PASSWORD=$(openssl rand -base64 18)|" deploy/.env
sed -i "s|^MYSQL_PASSWORD=.*|MYSQL_PASSWORD=$(openssl rand -base64 18)|" deploy/.env
sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -base64 48)|" deploy/.env

# ③ 构建并启动（首次会拉基础镜像 + 编译后端，10–30 分钟，取决于网速）
docker compose -f deploy/docker-compose.yml up -d --build

# ④ 看状态
docker compose -f deploy/docker-compose.yml ps
docker compose -f deploy/docker-compose.yml logs -f gateway
```

浏览器访问 `http://服务器公网IP/`。

**数据库表不需要手动导入**：`user-service` / `library-service` 启动时会用
`classpath:db/schema.sql` 自动建表（`spring.sql.init.mode=always`，`CREATE TABLE IF NOT EXISTS`）。
`database/mysql-schema.sql` 是换机器/建库用的离线脚本（**内含 DROP TABLE**，别对运行中的库执行）。

### 初始化演示数据（可选）

```bash
# 纯标准库脚本，服务器上只要有 python3 即可
python3 scripts/seed_demo_data.py
```

演示账号：`fantasy / fantasy123`。

## 3. 配置说明

所有敏感配置都在 `deploy/.env`（已 gitignore），不写进镜像：

| 变量 | 说明 |
| --- | --- |
| `MYSQL_ROOT_PASSWORD` | 容器首次初始化用 |
| `MYSQL_PASSWORD` | 应用账号 `fantasy` 的密码，由 `deploy/mysql-init/01-create-db.sh` 创建 |
| `JWT_SECRET` | 网关签发/校验 token 用，**必须换**，否则任何人都能伪造登录态 |
| `INTERNAL_KEY` | 服务间身份头签名密钥（`X-User-*` 的 HMAC），**必须换**；网关签名、业务服务验签，缺失直接启动失败 |
| `WEB_PORT` | 对外 HTTP 端口，默认 80 |

业务层其余覆盖项写在 `docker-compose.yml` 的 `x-backend-env` 里（数据库地址、Redis 地址、上传目录等），
通过 Spring 的宽松绑定覆盖 jar 内 `application.yml` 的默认值，**不需要改代码**。

> 这两个密钥都没有默认值：`application.yml` 只保留 `${FANTASY_JWT_SECRET:}` / `${FANTASY_INTERNAL_KEY:}` 占位，
> 为空或过短时 `JwtUtil`、`AuthGlobalFilter`、`UserContextFilter` 会在启动阶段直接抛错。
> `server-install.sh` / `server-setup.sh` / `deploy-native-ubuntu.sh` 都会自动生成随机值写入 `.env`（或 `/opt/fantasy/fantasy.env`）。
>
> 本地开发的自动生成（`DevSecretBootstrap`，写 `.tools\dev-*.txt`）只在**源码工程内**生效——它要求从工作目录向上能找到
> `backend/pom.xml`，且 `prod` profile 下一律跳过。服务器上以 jar 方式运行（`/opt/fantasy`），永远命中不了这个条件，
> 所以少配密钥仍然会启动失败。

## 4. 关于 Nacos

默认**不用** Nacos：网关读取 `application-prod.yml` 里的静态服务地址（容器名 + 端口），
少一个容器、省 400–700MB 内存，故障点更少。

若答辩/演示需要展示服务注册与发现：

```bash
docker compose -f deploy/docker-compose.yml -f deploy/docker-compose.nacos.yml up -d --build
```

覆盖层会加一个 `nacos/nacos-server:v2.5.4` 容器，并把各服务的 `nacos.discovery.enabled` 打开。
注意 Nacos 启动较慢，前 30 秒网关可能返回 503，等久一点再刷新。

## 5. 日常运维

```bash
cd MusicPlatform

# 状态 / 日志
docker compose -f deploy/docker-compose.yml ps
docker compose -f deploy/docker-compose.yml logs -f gateway
docker compose -f deploy/docker-compose.yml logs --tail=200 user-service

# 更新代码后重新发布（只重建变化的镜像）
git pull
docker compose -f deploy/docker-compose.yml up -d --build

# 停止 / 启动
docker compose -f deploy/docker-compose.yml down          # 保留数据卷
docker compose -f deploy/docker-compose.yml up -d

# ⚠️ 千万不要随意执行 down -v，会删除 MySQL 数据卷
```

### 备份与恢复

```bash
# 备份数据库
docker compose -f deploy/docker-compose.yml exec -T mysql \
  sh -c 'exec mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction fantasy_music' \
  > backup-$(date +%F).sql

# 备份上传的头像
docker run --rm -v fantasy-music_uploads:/data -v "$PWD":/backup alpine \
  tar czf /backup/uploads-$(date +%F).tar.gz -C /data .

# 恢复
docker compose -f deploy/docker-compose.yml exec -T mysql \
  sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" fantasy_music' < backup-2026-10-29.sql
```

## 6. 加 HTTPS（有域名时）

最简单是把域名解析到服务器，然后用 Caddy 或 certbot：

```bash
sudo apt install -y certbot python3-certbot-nginx
sudo certbot --nginx -d music.example.com
```

或者把 80 改为 Nginx 反代 + 云厂商负载均衡卸载 HTTPS。
如果用了 CDN/负载均衡，记得让 `X-Forwarded-Proto` 透传（`deploy/nginx.conf` 已带）。

## 7. 故障排查

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `端口 80 被占用` | 宿主机已有 Nginx/Apache | `sudo systemctl stop nginx` 或把 `WEB_PORT` 改成 8081 |
| 页面打开但接口 502 | gateway 还没起来 | `docker compose logs -f gateway`，等 30–60 秒 |
| 更新后网页能开、所有接口 502，服务状态是 `activating`/反复重启 | `fantasy.env` 缺少代码新增的必填密钥（如 `FANTASY_INTERNAL_KEY`） | 新脚本会自动补齐；手动：往 `fantasy.env` 追加该密钥后 `systemctl restart fantasy@{user,music,library,gateway}`，用 `journalctl -u fantasy@gateway -n 50` 确认 |
| 接口 503 `Unable to find instance` | 没启用 Nacos 却用了 `lb://` 路由 | 确认网关 `SPRING_PROFILES_ACTIVE=prod`（默认 compose 已设置） |
| 所有接口 401/登录失败 | `JWT_SECRET` 改过但服务未重启 | `docker compose restart gateway user-service` |
| 头像 404 | Nginx 未代理 `/uploads/` | 确认用的是仓库里的 `deploy/nginx.conf` |
| 音频/头像 404，播放器提示「音频文件不可用（可能已丢失或编码不支持）」 | `location /uploads/` 少了 `^~`：下方 `\.(js|css|…|mp3)$` 正则 location 优先级更高，把 `/uploads/x.mp3` 抢走，去站点根目录 `try_files` 后 404（直连 8080 却是 200） | 改成 `location ^~ /uploads/`，`nginx -t && systemctl reload nginx`；仓库脚本已修正 |
| 中文乱码 / 时间差 8 小时 | 时区或连接参数问题 | 确认容器 `TZ=Asia/Shanghai`、JDBC URL 带 `serverTimezone=Asia/Shanghai` |
| 容器反复重启、日志 OOM | 内存不足 | 调小 `JAVA_OPTS` 的 `-Xmx`，或升级到 4GB |
| MySQL 表不存在且没自动建 | 应用账号权限不足 | 检查 `deploy/mysql-init/01-create-db.sh` 是否在**空数据卷**时执行过 |

排查顺序：`ps` 看谁没起 → `logs 服务名` 看报错 → `curl http://127.0.0.1/api/music/home` 分辨是网关还是 Nginx 的问题。

## 8. 上线前安全检查清单

- [ ] `deploy/.env` 里的 `JWT_SECRET`、两个 MySQL 密码都换成了随机值
- [ ] `deploy/.env` 没有提交到仓库（`.gitignore` 已覆盖）
- [ ] 安全组只放行 80/443，**8080 不对公网开放**
- [ ] `uploads` 卷已持久化（头像重启不丢）
- [ ] 已配置数据库定时备份
- [ ] 未把 `database/mysql-schema.sql`（含 DROP TABLE）导入生产库

## 9. 低内存机型的预编译部署（1–2GB 内存推荐）

阿里云轻量应用服务器常见 **1 核 1GB / 2 核 1GB** 配置，在服务器上编译本项目会直接 OOM
（Maven/Node 构建本身就要 1GB 以上）。改用**本机构建、传产物**的方式：

```powershell
# ① 本机（Windows）：构建后端与前端
cd backend; mvn -B -DskipTests package; cd ..
cd frontend; npm run build; cd ..

# ② 本机打包（产出 dist-deploy\fantasy-deploy-kit.tar.gz，约 220MB）
powershell -ExecutionPolicy Bypass -File scripts\package-deploy-kit.ps1
```

```bash
# ③ 把 tar.gz 传到服务器（scp 或宝塔文件管理），然后解压执行
tar xzf fantasy-deploy-kit.tar.gz && cd fantasy-deploy-kit
bash server-install.sh
```

`server-install.sh` 会自动完成：内存不足 2GB 时创建 4GB swap → 安装 Docker →
处理 80 端口被宝塔 nginx 占用的情况 → 生成带随机密码的 `.env` → 构建并启动 → 等待接口就绪。

这个包与 `deploy/docker-compose.yml` 的差别：

| 项 | 常规部署 | 预编译部署 |
| --- | --- | --- |
| 服务器需要 Maven/Node/JDK | 需要（镜像内含构建阶段） | **不需要**，只跑 `eclipse-temurin:21-jre` 与 `nginx:alpine` |
| 服务器下载量 | 约 1.2GB（maven + node 基础镜像） | 约 250MB（两个运行时镜像） |
| JVM 堆 | 128–512MB | **64–256MB**（小内存专用） |
| MySQL 占用 | 默认约 400MB | `innodb_buffer_pool_size=64M` + 关 `performance_schema`，约 200MB |
| 适用 | 4GB 以上内存 | 1–2GB 内存（靠 swap 兜底） |

> 1GB 机型即便这样压，四个 JVM + MySQL 仍需 1.5GB 左右，靠 swap 才能跑起来，
> 首次启动会明显变慢。能升到 2C4G 体验会好很多。

## 10. 国内服务器推荐：Ubuntu 原生部署（不依赖 Docker Hub）

**实测结论（阿里云 ECS 华东1，2026-10）**：国内服务器往往**完全拉不到 Docker 镜像**：

| 目标 | 结果 |
| --- | --- |
| `registry-1.docker.io` / `auth.docker.io` | 超时 |
| `get.docker.com`（官方安装脚本） | 超时 |
| 国内镜像站 `docker.xuanyuan.me` | 小镜像可以（`nginx:1.27-alpine` 80MB 成功） |
| 同上，拉 `eclipse-temurin:21-jre-jammy`（200MB） | **卡死**（1200 秒未完成） |
| 同上，拉 `mysql:8.0`（600MB） | 连接被重置 |
| **Ubuntu 官方源（阿里云内网镜像）** | **60MB/s** ✅ |

所以国内服务器**不要走 Docker**，用 `deploy/deploy-native-ubuntu.sh` 走 apt 原生部署
（JDK 21 + MySQL + Redis + Nginx 全部来自 Ubuntu 源，一条命令装完）：

```bash
# 前置：服务器上已有预编译部署包（见第 9 节），解压到 /root/fantasy-deploy-kit
scp deploy/deploy-native-ubuntu.sh root@<服务器IP>:/root/
ssh root@<服务器IP> 'bash /root/deploy-native-ubuntu.sh'
```

脚本做的事：apt 安装 `openjdk-21-jre-headless nginx mysql-server redis-server` →
生成随机数据库密码与 JWT secret（`/opt/fantasy/fantasy.env`，权限 600）→
建库 `fantasy_music` 与账号 `fantasy` → 写入 MySQL 小内存调优 →
用 **systemd 模板单元 `fantasy@<svc>`** 管理 4 个 `java -jar` 进程 →
Nginx 站点托管 `dist` 并把 `/api`、`/uploads` 反代到 `127.0.0.1:8080`。

| 项 | 说明 |
| --- | --- |
| 应用目录 | `/opt/fantasy/{jars,web,config,uploads,logs}` |
| 配置/密钥 | `/opt/fantasy/fantasy.env`（含数据库密码、JWT secret） |
| 网关服务发现 | `/opt/fantasy/config/application-prod.yml` 覆盖 jar 内的容器名，改指 127.0.0.1 |
| 监听地址 | 4 个服务只监听 `127.0.0.1`，公网仅 Nginx 的 **80** 端口可达 |
| 内存占用 | 4 个 JVM 合计约 1.2GB，加上 MySQL/Redis 总占用约 2.4GB（4GB 机型充裕） |

日常运维：

```bash
systemctl status  fantasy@gateway          # 单个服务状态
systemctl restart fantasy@user             # 重启某个服务
journalctl -u fantasy@user -n 100 -f       # 看日志
systemctl restart fantasy@user fantasy@music fantasy@library fantasy@gateway
nginx -t && systemctl reload nginx         # 改 Nginx 后重载
```

## 11. 同步更新到已部署的服务器

改完代码后**不需要重新部署整套**，用增量更新：本机一条命令完成「构建 → 打包 → 上传 → 覆盖 → 只重启受影响的服务 → 验证」。

```powershell
# 前后端都改了（默认）
powershell -ExecutionPolicy Bypass -File scripts\push-update.ps1 -Server 101.37.173.194 -Key <密钥.pem>

# 只改前端：跳过后端编译
scripts\push-update.ps1 -Server <IP> -Key <pem> -SkipBuild

# 只改后端：跳过前端构建与上传
scripts\push-update.ps1 -Server <IP> -Key <pem> -NoWeb

# 强制覆盖并重启全部服务（怀疑文件没更新时用）
scripts\push-update.ps1 -Server <IP> -Key <pem> -Force
```

服务器端逻辑（`deploy/update-server.sh`）：

| 步骤 | 行为 |
| --- | --- |
| 环境预检 | 检查 `/opt/fantasy/fantasy.env`：`FANTASY_JWT_SECRET`（≥32 字符）、`FANTASY_INTERNAL_KEY`（≥16 字符）缺失或过短时**自动生成补齐**；密钥一旦变动就重启全部四个服务 |
| jar 比对 | 逐个算 sha256，**只覆盖变化的** jar，并记下要重启的服务 |
| 前端比对 | 目录整体哈希，变化才替换（静态文件，**无需重启**任何服务） |
| 重启 | 按 `user → music → library → gateway` 顺序，**只重启有变化的** |
| 自检 | 轮询 `/api/music/home` 到 200，逐个服务核对「进程在跑 + 端口在听」，失败时直接抓 `journalctl` 里的报错行 |

> **为什么加预检（真实事故）**：代码里后来新增了必填密钥 `fantasy.internal.key`，
> 但服务器上的 `fantasy.env` 是更早生成的、只有 `FANTASY_JWT_SECRET`。
> 更新更新脚本覆盖 jar 后，四个服务全部因为「密钥未配置」启动失败并从 systemd 反复重启，
> 表现是**网页能打开、所有接口 502**（Nginx 找不到 8080 后背的服务）。
> 现在 `update-server.sh` 会在动任何文件之前把缺失的密钥补齐并告警，不会再出现这种「环境漂移」事故。
> 手动补救（老版本脚本部署过、已经踩坑时）：
>
> ```bash
> sudo bash -c 'printf "FANTASY_INTERNAL_KEY=%s\n" "$(openssl rand -hex 32)" >> /opt/fantasy/fantasy.env; chmod 600 /opt/fantasy/fantasy.env'
> sudo systemctl restart fantasy@user fantasy@music fantasy@library fantasy@gateway
> ```

> **改表结构不会自动生效**：服务只执行 `CREATE TABLE IF NOT EXISTS`，
> 给已有表加字段必须手动 `ALTER TABLE` 并同步 `db/schema.sql`。

## 12. 开发期「准实时」同步（watch 模式）

改一行就想在线上立刻看到？开一个文件监听进程，保存即自动构建并同步到服务器：

```powershell
# 只同步前端（改完 4-7 秒线上生效，不重启任何后端服务）
powershell -ExecutionPolicy Bypass -File scripts\watch-update.ps1 -Server <IP> -Key <pem>

# 同时监听后端（只重启改动的那个服务，约 20-40 秒生效）
scripts\watch-update.ps1 -Server <IP> -Key <pem> -WithBackend
```

实测耗时（阿里云 ECS，本机上行约 9MB/s）：

| 改动类型 | 自动完成的事 | 线上生效 |
| --- | --- | --- |
| 前端 `src/` / `public/` / `index.html` | `vite build` → 上传 29MB → 替换静态文件 | **4–7 秒** |
| 某个后端服务 `src/` | `mvn package` → 上传该 jar → 只重启该服务 | **20–40 秒** |
| `fantasy-common*` | 视为全部服务受影响，重启 4 个 | **40–60 秒** |

实现要点（踩过的坑都在里面）：

- **轮询哈希**而非文件事件：编辑器的原子保存 / IDE 临时文件不会漏判；
- **写入去抖**：连续保存会被合并成一次构建；
- **产物去重**：构建结果与上次上传的一致（例如只改了注释）就跳过 29MB 上传；
- **大文件用「大小 + mtime」**：`public/audio` 有 27MB 音频，全文哈希太浪费；
- **先停服务再覆盖 jar**：否则旧 JVM 会从新包加载残留类抛 `NoClassDefFoundError`。

> 想要**真正零延迟**的热更新，只有在本机开发时才有（`npm run dev` 的 HMR）。
> 服务器上跑的是生产构建产物，后端 Java 的最小生效粒度就是「重启进程」。






