# AGENTS.md

本文件是给后续 AI 编码代理的项目约束。**优先级：用户当前明确指令 > 本文件 > 通用习惯。**
开始任务前请先通读本文件；如果项目工作流发生变化，同步更新本文件并提交推送。

## 1. Git 工作流：写代码前先变基拉取，写完后提交并推送（不需要用户再提醒）

### 1.1 写代码之前：必须先变基拉取

动手改任何代码前，先把远端最新提交同步下来，禁止基于过期代码直接开发：

```powershell
git status --short                     # 确认工作区状态
git fetch origin
git pull --rebase origin <当前分支>     # 本项目默认 master
```

- 工作区有未提交改动时，先 `git stash`/`git stash -u` 暂存（或先提交），不要带着脏工作区变基。
- 拉取一律用 `--rebase`，不要用默认 merge 制造无意义的 merge 提交。
- **出现冲突必须解决完再写代码**：
  1. `git status` 列出冲突文件，逐个打开解决；保留双方意图，不要图省事整段覆盖别人的改动；
  2. 解决后 `git add <冲突文件>`，执行 `git rebase --continue`；
  3. 冲突解决后先跑对应验证（编译、接口、冒烟测试），通过后再继续；
  4. 确实无法安全解决时执行 `git rebase --abort` 回到变基前状态，并在回复中说明冲突点，不要强推或删除别人的提交；随后按下方“拉取失败处理”询问用户重试或跳过。
- 变基完成、无冲突、工作区干净之后，才开始写代码。
- 即使是纯文档/配置改动，也先执行这一步；本次任务完全不需要改代码时同样先拉取。
- **拉取/变基失败的处理（必须询问用户，不能自行决定）**：
  1. 第一次失败（网络、认证/权限、远端异常，或冲突无法安全解决导致 `git rebase --abort`）：立即暂停，向用户弹出选择——「重试本次拉取」或「跳过本次拉取」，等用户明确选择后再继续。
  2. 用户选择重试：再执行一次 `git pull --rebase`（有冲突仍按上面的流程解决）；如果**第二次仍然失败**，直接跳过本次拉取流程，不再询问用户，继续后续任务。
  3. 跳过本次拉取后：在最终回复中写明「本次未成功拉取」、失败原因，以及“可能基于过期代码开发”的风险提示，并建议用户稍后自行拉取；不要隐瞒。
  4. 用户选择跳过：同样按上一条记录说明后继续。

### 1.2 写代码之后：必须提交并推送

完成任何一个功能、修复、脚本、文档或数据库改动，并且验证通过后，**直接执行 `git add` + `git commit` + `git push`**：

- 不要问“要不要提交/推送”，不要等用户说“提交 git”。
- 提交前：
  1. 运行对应验证（见第 5 节）；
  2. `git status --short` 检查改动，只 `git add` 本次相关文件；
  3. 不要提交 `target/`、`node_modules/`、`frontend/dist/`、`logs/`、`uploads/`、`docs/`、`database/backup/`、`scripts/report_build/`、`assets/report/`、`shots/`、`mobile/dist/` 等生成物或本地文件；
  4. commit message 用中文 + Conventional Commits 前缀：`feat(auth): ...`、`fix(ui): ...`、`chore(db): ...`、`docs: ...`；
  5. commit 正文写清「改了什么、为什么、验证了什么」。
- 一次任务包含多个独立变更时拆成多个 commit；不要混入无关改动。
- 提交后立即推送：`git push origin HEAD`（首次推送新分支用 `git push -u origin HEAD`）。
  - **推送失败的处理（必须询问用户，不能自行决定）**：
    1. 第一次推送失败（非快进、认证/权限、网络、远端钩子拒绝等）：立即暂停，向用户弹出选择——「重试本次推送」或「跳过本次推送」，等用户明确选择后再继续。
    2. 用户选择重试：再推一次；若失败原因是非快进，先按 1.1 重新 `git pull --rebase`（这次重拉本身失败则按 1.1 的失败处理规则处理）后再推。如果**第二次仍然失败**，直接跳过本次推送，不再询问用户。
    3. 跳过本次推送后：最终回复必须给出 commit hash、失败原因，并明确标注「未推送」；不要用 `--force` 强推或改写历史来绕过。
    4. 用户选择跳过：同样按上一条给出 commit hash 并标注「未推送」及原因。
  - 不要用 `git push --force`；确需强推时先告知用户，并改用 `git push --force-with-lease`。
- 推送后工作区应干净（`git status --short` 为空，或只剩明确说明的本地生成物），`git status -sb` 与 origin 同步。
- 最终回复必须包含 commit hash 和推送结果（目标分支 + 是否推送成功）；确实未推送时必须说明原因。
- 例外：用户明确说“先不提交/不要提交/不要推送”时，遵从用户。

## 2. 改数据库必须同时改建库脚本（硬性要求）

### 2.1 MySQL

服务建表脚本：

- `backend/fantasy-user-service/src/main/resources/db/schema.sql`
- `backend/fantasy-library-service/src/main/resources/db/schema.sql`

应用启动时会以 `spring.sql.init.mode: always` 自动执行。中央建库脚本：

- `database/mysql-schema.sql`（由 `mysqldump --no-data` 生成，当前 54 张表）

**任何新增/修改表、字段、索引、外键、字段注释，必须同时完成：**

1. 修改对应服务的 `db/schema.sql`；
2. 启动/确认 MySQL 后执行 `scripts\export-db.ps1 -SchemaOnly`，重新生成 `database/mysql-schema.sql`；
3. 若表数量、表说明、重置流程变化，更新 `database/README.md`；
4. 若涉及种子数据、演示账号或重置行为，同步更新 `scripts/reset-db.ps1`、`scripts/seed_*.py` 和相关 README；
5. 验证建库脚本可用：至少检查 `CREATE TABLE` 数量；如需导入验证，使用临时库（如 `fantasy_music_schema_check`），验证后删除。

**重要：`CREATE TABLE IF NOT EXISTS` 不会给已有数据库补字段/索引。**
如果改的是已有表，必须额外提供升级路径：

- 推荐：在 `database/migrations/` 下新增一次性迁移 SQL，并在 `database/README.md` 写明执行顺序；
  本机用 `scripts\apply-migrations.ps1` 按序执行（自动记录到 `schema_migrations`，可重复跑）；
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
- 服务端口：gateway `8080`、user `8081`、music `8082`、library `8083`、ai（可选）`8084`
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
- **图片一律本地上传**：所有图片字段（头像、封面、动态配图、广告素材、歌曲/专辑封面等）都从本机选文件，走 `POST /api/user/uploads/image?kind=...`，不要给用户暴露手填图片 URL 的输入框；新增图片用途时在 `MediaUploadService.IMAGE_KIND_DIRS` 登记 `kind → 目录`，前端优先复用 `components/ImageUploadInput.vue` 与 `api/upload.js`。
- 数据库访问使用 MyBatis-Plus；Redis key 统一走 `RedisKeys`，不要散落硬编码。
- PowerShell 脚本含中文时必须保存为 **UTF-8 with BOM**，并用 `System.Management.Automation.Language.Parser` 做语法检查；不要使用 `$home` 这类保留变量。
- 测试不要给真实手机号/邮箱发短信/邮件；使用测试白名单：
  - 手机号：`13800000000` / `13800000001`
  - 邮箱：`test@fantasy.fm` / `test2@fantasy.fm`
- AI 配置：密钥放 `.tools/ai-key.txt`（已 gitignore），模型 / 语音识别参数放 `.tools/ai-env.txt`（每行 KEY=VALUE，`start-backend.ps1` / `start-dev.ps1` 会自动加载到进程环境）；当前本机默认 DeepSeek（`AI_BASE_URL=https://api.deepseek.com`、`AI_MODEL=deepseek-chat`）。**不要把密钥写进仓库、提交信息或日志**；没有密钥时 AI 服务自动降级（歌词模板 / 仅敏感词审核）。
- 演示账号：`fantasy/fantasy123`、`vip_member/vip123456`（普通 VIP）、`svip_member/svip123456`（超级 SVIP）、`internal_test/test123456`、歌手 `artist_demo/artist123456`、管理员 `admin/admin123456`。
- 测试结束后删除测试用户、测试评论、测试播放记录和相关 Redis key。
- `docs/` 是本地目录（已 gitignore）：需求任务清单 `docs/需求任务清单.xlsx`、架构文档、交付说明都不提交。实现需求后按用户习惯更新本地 Excel，但不要覆盖用户已有行/状态。
- 新增/修改功能后同步更新 `README.md`；涉及接口、表结构、Redis key 时同步更新 `docs/架构与接口说明.md`（本地）。

## 6. 收尾：重启受影响的服务，清掉临时测试进程

### 6.1 改完代码后主动重启受影响的服务（含 IDEA 里运行的，长期约定）

用户要求：**只要本次改动需要重启某个微服务或前端，就由 agent 直接重启，不需要再问用户**。
包括服务是他自己在 IDEA 里 Run 的：照常停掉再以新版本启动，并在最终回复里说明。

判断服务是谁启动的：看 `8080~8084` 端口的监听进程，`java.exe` 命令行含 `idea_rt.jar` / `IntelliJ`
即 IDEA 启动；命令行是 `-jar ...\target\...jar` 则是脚本启动。两者都可以按下面步骤重启。

后端（以 user-service 为例）：

1. 停旧进程：`Get-NetTCPConnection -State Listen -LocalPort 8081` 取 PID，
   核对命令行含 `fantasy-user-service` 后 `taskkill /T /F /PID <pid>`；
   IDEA 启动的也照样停（IDEA 运行面板会显示进程结束，属预期，不要动 IDE 窗口本身）。
2. 重新构建（改哪个模块就重建哪个，`fantasy-common` 改动要连带重建）：
   ```powershell
   cd backend
   mvn -o -B -DskipTests -pl fantasy-common,fantasy-user-service -am package
   ```
3. 启动新版本：优先 `scripts\start-dev.ps1 -Services user`（自动带 dev profile）；
   脚本不可用时直接
   `java -jar backend\fantasy-user-service\target\fantasy-user-service.jar --spring.profiles.active=dev`，
   并把 PID 写进 `logs\user-service.pid`（这样 `scripts\stop-backend.ps1` 能停到它）。
4. 等端口就绪后做一次最小验证（登录/接口或冒烟脚本），确认新版本生效。

服务、端口与 jar 对应关系：

| 服务 | 端口 | 模块 / 启动 jar |
| --- | --- | --- |
| fantasy-gateway | 8080 | `backend/fantasy-gateway/target/fantasy-gateway.jar` |
| fantasy-user-service | 8081 | `backend/fantasy-user-service/target/fantasy-user-service.jar` |
| fantasy-music-service | 8082 | `backend/fantasy-music-service/target/fantasy-music-service.jar` |
| fantasy-library-service | 8083 | `backend/fantasy-library-service/target/fantasy-library-service.jar` |
| fantasy-ai-service | 8084 | `backend/fantasy-ai-service/target/fantasy-ai-service.jar`（首次需先构建；`start-dev.ps1` 默认包含 ai） |

前端：改了 `frontend/src`、`vite.config.js`、`.env*` 后重启 Vite（kill 5173 上的 node 进程 → `npm run dev`），
并确认页面加载的是新代码；纯 CSS/组件改动 HMR 会自动生效，但收尾时仍要确认 dev server 在运行。

重启后在最终回复里说明：重启了哪些服务、现在是脚本进程还是仍在 IDEA、各端口状态。
提醒用户：若之后想在 IDEA 里重新 Run，先 `scripts\stop-backend.ps1` 停掉脚本进程，避免端口冲突。

例外：用户明确说「先不要重启 / 我自己重启」时遵从；IDE 编辑器窗口本身、其他项目进程、MySQL/Redis 容器不动。

### 6.2 临时测试进程必须清掉

正式服务按 6.1 重启并保留运行；但**自己为验证额外启动的临时实例和测试工具必须清掉**：

- 临时端口实例（如为验证新代码临时起的 `18080` / `18081`）、临时 gateway 配置、临时日志；
- Playwright / e2e 跑完残留的无头浏览器（`msedge.exe` / `chrome.exe` 且命令行含 `--headless` 或临时 `scoped_dir` 用户目录），
  用 `taskkill /T /F /PID <pid>` 连同子进程一起结束；
- 临时测试脚本（`frontend/node_modules/` 下的 `*_check.mjs`、`e2e_*`、`_probe*.mjs`、`scripts/_*.py`）用完删除；
- 结束前确认这些临时端口已释放，并在最终回复说明清理情况。

### 6.3 不要误停

- 用户 IDE 的编辑器窗口、其他项目的进程、正常打开的浏览器（无 `--headless`）一律不动；
- `fantasy-mysql`（3307）、`fantasy-redis`（6380）这类基础设施容器是项目依赖，不是测试进程，默认保留运行；
  只有用户明确要求时才 `docker stop`（不要 `docker rm`、不要删数据卷）；
- 只停本项目对应的进程：停止前核对 PID / 命令行 / 工作目录，不要按名字批量杀 `java.exe`、`node.exe`。

## 7. 明确不要做

- 不要改写已推送的历史、不要 `git push --force` / 强推（确需强推时先告知用户并改用 `--force-with-lease`）。
- 不要在拉取/推送失败时自行跳过或静默忽略：必须按第 1.1/1.2 节的失败处理规则询问用户重试或跳过，第二次仍失败才跳过，并在最终回复中说明。
- 不要删除 MySQL/Redis 容器或数据卷；不要把 `database/backup`、`docs`、日志、APK、构建产物提交进 git。
- 不要把真实短信/邮件 Webhook 用于非用户本人手机号/邮箱的测试。
- 不要在没有备份的情况下重置数据库或清空 Redis。
- 不要只改数据库而不同步建库脚本、迁移说明和重置/种子脚本。
- 不要在任务结束后留下临时验证实例（临时端口实例、临时 gateway 配置、无头浏览器、临时脚本，见第 6.2 节）；
  正式服务按 6.1 重启并保留运行，不要把所有服务一关了之。

## 8. 完成检查清单

- [ ] 写代码前已完成 `git pull --rebase` 变基拉取；有冲突已解决且冲突解决后验证通过
- [ ] 功能/修复已实现，并跑过对应验证（编译、接口、UI、冒烟测试）
- [ ] 数据库改动已同步 `schema.sql`、`database/mysql-schema.sql`、迁移/重置/种子脚本和 `database/README.md`
- [ ] 相关 README / 本地架构文档已更新
- [ ] 测试数据、测试账号、测试 Redis key 已清理
- [ ] 需要重启的微服务 / 前端已按 6.1 重启并验证（IDEA 里运行的也由 agent 停掉重起，已在回复说明）
- [ ] 临时验证实例（临时端口、临时 gateway 配置、无头浏览器、临时脚本）已清理，端口状态已在回复说明
- [ ] `git status` 已检查，只包含本次相关文件
- [ ] 拉取/推送如失败，已按规则询问用户重试或跳过；第二次仍失败的已跳过并在最终回复中说明
- [ ] 已 `git commit` 并 `git push` 到 origin 当前分支，最终回复给出 commit hash 和推送结果；确实未推送的已说明原因
