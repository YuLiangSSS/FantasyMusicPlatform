# AGENTS.md

本文件是给后续 AI 编码代理的项目约束。**优先级：用户当前明确指令 > 本文件 > 通用习惯。**
开始任务前请先通读本文件；如果项目工作流发生变化，同步更新本文件并提交。

## 1. 必须自动提交 Git（不需要用户再提醒）

完成任何一个功能、修复、脚本、文档或数据库改动，并且验证通过后，**直接执行 `git add` + `git commit`**：

- 不要问“要不要提交”，不要等用户说“提交 git”。
- **不要 `git push`**：用户自己推送；除非用户当次明确要求推送。
- 提交前：
  1. 运行对应验证（见第 5 节）；
  2. `git status --short` 检查改动，只 `git add` 本次相关文件；
  3. 不要提交 `target/`、`node_modules/`、`frontend/dist/`、`logs/`、`uploads/`、`docs/`、`database/backup/`、`scripts/report_build/`、`assets/report/`、`shots/`、`mobile/dist/` 等生成物或本地文件；
  4. commit message 用中文 + Conventional Commits 前缀：`feat(auth): ...`、`fix(ui): ...`、`chore(db): ...`、`docs: ...`；
  5. commit 正文写清「改了什么、为什么、验证了什么」。
- 一次任务包含多个独立变更时拆成多个 commit；不要混入无关改动。
- 提交后工作区应干净（`git status --short` 为空，或只剩明确说明的本地生成物）。
- 最终回复必须包含 commit hash，并注明“未推送”。
- 例外：用户明确说“先不提交/不要提交”时，遵从用户。

## 2. 改数据库必须同时改建库脚本（硬性要求）

### 2.1 MySQL

服务建表脚本：

- `backend/fantasy-user-service/src/main/resources/db/schema.sql`
- `backend/fantasy-library-service/src/main/resources/db/schema.sql`

应用启动时会以 `spring.sql.init.mode: always` 自动执行。中央建库脚本：

- `database/mysql-schema.sql`（由 `mysqldump --no-data` 生成，当前 12 张表）

**任何新增/修改表、字段、索引、外键、字段注释，必须同时完成：**

1. 修改对应服务的 `db/schema.sql`；
2. 启动/确认 MySQL 后执行 `scripts\export-db.ps1 -SchemaOnly`，重新生成 `database/mysql-schema.sql`；
3. 若表数量、表说明、重置流程变化，更新 `database/README.md`；
4. 若涉及种子数据、演示账号或重置行为，同步更新 `scripts/reset-db.ps1`、`scripts/seed_*.py` 和相关 README；
5. 验证建库脚本可用：至少检查 `CREATE TABLE` 数量；如需导入验证，使用临时库（如 `fantasy_music_schema_check`），验证后删除。

**重要：`CREATE TABLE IF NOT EXISTS` 不会给已有数据库补字段/索引。**
如果改的是已有表，必须额外提供升级路径：

- 推荐：在 `database/migrations/` 下新增一次性迁移 SQL，并在 `database/README.md` 写明执行顺序；
- 或者：明确告知用户先 `scripts\export-db.ps1` 备份，再执行 `scripts\reset-db.ps1 -Mode Full` 重建；
- **不能只改 `schema.sql` 就认为现有数据库会更新。**

不要将 `database/mysql-schema.sql` 直接导入正在使用的 `fantasy_music` 数据库（文件里有 `DROP TABLE`）；它是建库/换机器用的，不是日常迁移脚本。

### 2.2 Redis

- Redis 没有 schema，曲库源头是 `backend/fantasy-music-service/src/main/resources/data/catalog.json`。
- 新增/修改 Redis key 规划、初始化逻辑时：
  - 更新 `README.md` / `database/README.md` 中的 Redis key 表；
  - 确认 `scripts/reset-db.ps1 -Mode Redis` 或 music-service 启动导入能重建；
  - 测试后清理自己写入的测试 key，不要污染演示缓存。

### 2.3 数据安全

- 执行 `reset-db.ps1 -Mode Full`、`DROP DATABASE`、删除 Docker 容器/数据卷之前，必须先备份并提醒用户；不要擅自清空用户数据。
- 不要执行 `docker rm -f fantasy-mysql` / `docker rm -v fantasy-mysql` / `docker volume prune`。
- 用户数据优先：测试账号、测试评论、测试 Redis key 用完要清理，不要留在演示库里。

## 3. 项目速览

幻乐 Fantasy Music 是一个 Spring Cloud Alibaba 微服务 + Vue 3 的音乐平台，包含 Web 端和 Capacitor Android App。

- 后端：Java 21、Spring Boot 3.2、Spring Cloud Alibaba 2023、Nacos、Gateway、OpenFeign、MyBatis-Plus、MySQL 8、Redis、JWT
- 前端：Vue 3、Vite、Pinia、Vue Router、Capacitor
- 服务端口：gateway `8080`、user `8081`、music `8082`、library `8083`
- 基础设施：MySQL `3307`（容器 `fantasy-mysql`）、Redis `6380`（容器 `fantasy-redis`）、Nacos `8848`（可选）
- 主要功能：账户/鉴权、短信与邮箱验证码登录、曲库/搜索/推荐、播放器/歌词、收藏/歌单、评论论坛、VIP 与模拟支付、通知中心、封禁申诉、运营后台、移动端 App

## 4. 常用命令

### 后端（推荐 dev-lite，不需要 Nacos）

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-dev.ps1
powershell -ExecutionPolicy Bypass -File scripts\stop-backend.ps1
```

只改部分服务时：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-dev.ps1 -Services user,library
powershell -ExecutionPolicy Bypass -File scripts\start-dev.ps1 -Rebuild
```

编译/打包：

```powershell
cd backend
mvn -B -DskipTests package
# 依赖已缓存时可用 mvn -o -B -DskipTests package
```

完整 Nacos 模式（一般只在需要验证注册/配置中心时使用）：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-infra.ps1
powershell -ExecutionPolicy Bypass -File scripts\init-nacos-config.ps1
powershell -ExecutionPolicy Bypass -File scripts\start-backend.ps1
```

在 IDEA 里直接 Run 四个 `*Application` 也可以：`fantasy-common` 的 `DevSecretBootstrap`（`META-INF/spring.factories`）
会在源码工程内自动补齐缺失的 `FANTASY_JWT_SECRET` / `FANTASY_INTERNAL_KEY`（写入 gitignore 的 `.tools\dev-*.txt`），
只对能找到 `backend/pom.xml` 的工作目录生效、`prod` profile 跳过；不要把它改成「任何位置都自动生成」，生产必须继续严格失败。

### 前端

```powershell
cd frontend
npm run dev
npm run build
```

### 数据库

```powershell
scripts\reset-db.ps1 -Mode Full    # 清库重建 + 演示数据（破坏性，需确认）
scripts\reset-db.ps1 -Mode Vip     # 只刷新 VIP/内测/管理员演示账号
scripts\reset-db.ps1 -Mode Redis   # 只清空 Redis 并重新导入曲库
scripts\export-db.ps1              # 备份 MySQL（结构 + 数据）
scripts\export-db.ps1 -SchemaOnly  # 重新生成 database/mysql-schema.sql
```

说明见 `database/README.md`。

### 验证

```powershell
python scripts\smoke_test.py
python scripts\smoke_test_vip_comment.py
cd frontend; node scripts\e2e_new_features.mjs
```

改前端 UI 后还要用 Playwright 检查桌面和手机视口（至少 390×844、360×640），确保无横向溢出、无控制台错误。

### 移动端 APK

```powershell
npm run mobile:apk
# 或
powershell -ExecutionPolicy Bypass -File frontend\android\build-apk.ps1 -NoOpen
```

## 5. 代码与质量约定

- 后端统一返回 `Result<T>`，业务错误用 `ErrorCode` / `BizException`；中文提示保持与现有风格一致。
- 新增接口注意网关白名单与 JWT 鉴权；需要用户身份的接口从 `UserContext` 取 userId。
- 前端保持 Vue 3 Composition API、现有 `stores/`、`api/`、`components/` 结构；新页面要兼顾桌面和手机端。
- 数据库访问使用 MyBatis-Plus；Redis key 统一走 `RedisKeys`，不要散落硬编码。
- PowerShell 脚本含中文时必须保存为 **UTF-8 with BOM**，并用 `System.Management.Automation.Language.Parser` 做语法检查；不要使用 `$home` 这类保留变量。
- 测试不要给真实手机号/邮箱发短信/邮件；使用测试白名单：
  - 手机号：`13800000000` / `13800000001`
  - 邮箱：`test@fantasy.fm` / `test2@fantasy.fm`
- 演示账号：`fantasy/fantasy123`、`vip_member/vip123456`、`internal_test/test123456`、管理员 `admin/admin123456`。
- 测试结束后删除测试用户、测试评论、测试播放记录和相关 Redis key。
- `docs/` 是本地目录（已 gitignore）：需求任务清单 `docs/需求任务清单.xlsx`、架构文档、交付说明都不提交。实现需求后按用户习惯更新本地 Excel，但不要覆盖用户已有行/状态。
- 新增/修改功能后同步更新 `README.md`；涉及接口、表结构、Redis key 时同步更新 `docs/架构与接口说明.md`（本地）。

## 6. 明确不要做

- 不要 `git push`、不要改写历史、不要强推。
- 不要删除 MySQL/Redis 容器或数据卷；不要把 `database/backup`、`docs`、日志、APK、构建产物提交进 git。
- 不要把真实短信/邮件 Webhook 用于非用户本人手机号/邮箱的测试。
- 不要在没有备份的情况下重置数据库或清空 Redis。
- 不要只改数据库而不同步建库脚本、迁移说明和重置/种子脚本。

## 7. 完成检查清单

- [ ] 功能/修复已实现，并跑过对应验证（编译、接口、UI、冒烟测试）
- [ ] 数据库改动已同步 `schema.sql`、`database/mysql-schema.sql`、迁移/重置/种子脚本和 `database/README.md`
- [ ] 相关 README / 本地架构文档已更新
- [ ] 测试数据、测试账号、测试 Redis key 已清理
- [ ] `git status` 已检查，只包含本次相关文件
- [ ] 已 `git commit`，并在最终回复中给出 commit hash 和“未推送”
