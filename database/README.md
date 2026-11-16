# 数据库初始化与重置（MySQL + Redis）

项目的数据分两部分：

| 存储 | 内容 | 说明 |
| --- | --- | --- |
| MySQL（容器 `fantasy-mysql`，端口 3307） | 用户、收藏、歌单、歌单收藏、播放记录/进度、下载记录、评论、VIP/星币订单、交易退款单、收款账户、审计日志、签到、通知、封禁申诉、关注与私信（含会话表）、内容举报、推荐偏好/曝光记录/周报快照、签到收益账户/流水、音乐人关注关系等业务表，外加 SVC-02 曲库后台 7 张表（`cre_singer_info` / `music_*` / `music_song_audit`），共 63 张业务表（另有 `schema_migrations` 迁移记录表，合计 64 张表） | 有表结构，可导出建库脚本 |
| Redis（容器 `fantasy-redis`，端口 6380） | 曲库索引、播放量排行、热搜、推荐缓存、JWT 黑名单、**封禁用户 ZSet（score=解封时间）/ 管理员 ID 缓存**等 | 无 schema，属于可重建数据；曲库源头是 `catalog.json`，封禁/管理员缓存由各服务运行时维护（见 `RedisKeys`） |

## 一、MySQL 建库脚本

[`mysql-schema.sql`](mysql-schema.sql) 由 `mysqldump --no-data` 生成，包含：

- `CREATE DATABASE IF NOT EXISTS fantasy_music`
- 64 张表的 `CREATE TABLE`（含索引、注释）：含 `t_notification` 站内消息通知、`t_appeal` 封禁申诉、`t_report` 内容举报工单、
  `t_play_progress` 播放进度、`t_play_download_record` 下载记录、`t_user_third_account` 收款账户、
  `t_audit_log` 审计日志、`t_sign_in_record` 每日签到、`t_user_follow` 关注、`t_social_message` 私信，
  `t_wallet` / `t_wallet_tx` / `t_coin_order` 星币体系，以及 SVC-04 新增的 `pl_playlist_favorite` 歌单收藏关系、音乐人主页的关注关系 `cre_singer_follow`
- SVC-02 曲库后台 7 张表：`cre_singer_info`、`music_category`、`music_album`、`music_song`（含审核/发布状态）、
  `music_lyric`、`music_song_tag`、`music_song_audit`（审核记录）。曲库对外读取仍走 Redis
- 每次导入前会 `DROP TABLE IF EXISTS`，可重复执行

手动导入（只建表，不写演示数据）：

```powershell
cmd /c "docker exec -i fantasy-mysql mysql -uroot -pFantasy@2026 < database\mysql-schema.sql"
```

> 服务启动时本身也会执行 `spring.sql.init.mode: always` 和各自的 `db/schema.sql`，所以“删库 → 重启后端”也会自动建表。`mysql-schema.sql` 主要用于手工建库、换机器、或想先看清楚表结构。

## 二、Redis 初始化

Redis 没有“建库脚本”，因为曲库数据不是手写 SQL，而是：

```
backend/fantasy-music-service/src/main/resources/data/catalog.json
        ↓ music-service 启动时 seed-enabled=true
Redis 里的 fantasy:music:* 索引 / 排行 / 热搜
```

所以初始化/重置 Redis 的方式是：

```powershell
# 清空 Redis，并以 dev profile 重启 music-service，让它重新导入 catalog.json
scripts\reset-db.ps1 -Mode Redis
```

> `scripts\reseed-catalog.ps1` 是给 Nacos 全量模式用的旧脚本，不会自动加 `dev` profile；本地 dev-lite 请统一使用 `reset-db.ps1 -Mode Redis`。

用户收藏、歌单等真实数据在 MySQL 里，不在 Redis；清空 Redis 只会丢失缓存/登录黑名单等可重建数据。

## 三、一键重置（推荐）

```powershell
# 全量重置：清空 MySQL + Redis，重建表，恢复演示账号/歌单/论坛数据
scripts\reset-db.ps1 -Mode Full

# 跳过交互确认（脚本/CI）
scripts\reset-db.ps1 -Mode Full -Force

# 只刷新 VIP / 内测演示账号，不清空其他数据
scripts\reset-db.ps1 -Mode Vip

# 只重置 Redis 曲库索引
scripts\reset-db.ps1 -Mode Redis

# 只重建空库，不写演示数据
scripts\reset-db.ps1 -Mode Full -SkipSeed
```

`Full` 的执行流程：

1. 停止后端（`scripts\stop-backend.ps1`）；
2. 启动 `fantasy-mysql` / `fantasy-redis`；
3. `DROP DATABASE fantasy_music` 后重新 `CREATE DATABASE`；
4. `FLUSHDB` 清空 Redis；
5. `scripts\start-dev.ps1` 启动 4 个服务（启动时自动建表，music-service 自动导入曲库）；
6. 依次执行 `seed_demo_data.py`（fantasy 账号、收藏、歌单、播放记录）和 `seed_vip_accounts.py`（VIP/内测账号、论坛演示数据）。

> `Full` 是破坏性操作。执行前建议先备份：
> ```powershell
> scripts\export-db.ps1
> ```

## 四、VIP 过期了怎么重置

VIP 有效期存在 MySQL 的 `t_user` 表：

- `vip_type`：`NORMAL` / `EXPERIENCE` / `VIP`
- `vip_expire_time`：到期时间

推荐做法（不重置整库）：

```powershell
scripts\reset-db.ps1 -Mode Vip
```

它实际执行的是 `python scripts\seed_vip_accounts.py`，效果：

- `vip_member` / `vip123456`：`VIP`，到期时间 = 当前时间 + 2 天
- `internal_test` / `test123456`：`TESTER` + `VIP`，到期时间 = 当前时间 + 365 天
- `fantasy` / `fantasy123`：如果只有注册时赠送的 3 天体验卡，会复位成 `NORMAL`（保证「普通账号」演示状态与
  `smoke_test_vip_comment.py` 的「普通账号未开通 VIP」断言一致；手动开通过的正式 VIP 不会被改）
- 同时幂等补齐论坛演示评论，不影响其他用户和歌单

也可以手动 SQL 给任意账号续期：

```sql
USE fantasy_music;
UPDATE t_user
SET vip_type = 'VIP',
    vip_expire_time = DATE_ADD(NOW(), INTERVAL 7 DAY)
WHERE username = 'fantasy';
```

如果只是演示“VIP 过期”效果：登录 `internal_test`，在「我的 → 个人中心」最下方有「VIP 续费测试」面板，可以一键模拟过期或免费续费，不需要动数据库。

## 五、备份与还原

```powershell
# 导出完整 MySQL 快照（含结构和数据）到 database\backup\
scripts\export-db.ps1

# 只重新生成建库脚本
scripts\export-db.ps1 -SchemaOnly
```

还原完整快照：

```powershell
cmd /c "docker exec -i fantasy-mysql mysql -uroot -pFantasy@2026 < database\backup\fantasy_music_YYYYMMDD-HHmmss.sql"
```

Redis 不需要备份：它保存的是可重建的曲库索引和缓存；需要时用 `reset-db.ps1 -Mode Redis` 重新生成即可。

## 六、Docker 注意事项

- MySQL 数据在容器卷里，`docker stop` / `docker start` **不会**丢数据；Docker Desktop 崩溃后重新 `start-dev` 即可恢复。
- 不要执行 `docker rm -f fantasy-mysql`、`docker rm -v fantasy-mysql` 或 `docker volume prune`，否则可能连同数据卷一起删除。需要“重置”时用本目录的脚本。
- `start-infra.ps1` 新建容器时已使用命名卷 `fantasy_mysql_data` / `fantasy_redis_data`（仅对之后新建的容器生效；已存在的容器仍使用原来的卷）。
- 如果确实要删除容器重建，先执行 `scripts\export-db.ps1` 备份，再重建容器并导入快照。

## 七、结构变更（migrations）

`CREATE TABLE IF NOT EXISTS` 只会建「不存在的表」，**给已有表加字段/索引它不会做任何事**，
所以每次改结构都要同时提供一次性迁移脚本。

本机推荐用脚本按文件名顺序执行（自动记录到 `schema_migrations`，可重复执行、不会重复跑同一份）：

```powershell
scripts\apply-migrations.ps1              # 执行所有未执行的迁移
scripts\apply-migrations.ps1 -DryRun      # 只列出待执行项
scripts\apply-migrations.ps1 -Force       # 忽略记录全部重跑
```

> 迁移脚本未必幂等（例如 `20261103-user-no.sql` 是 `ALTER TABLE ... ADD COLUMN`，跑第二遍会报错），
> 本机请统一用 `apply-migrations.ps1`，不要手工 `mysql < xxx.sql`。
> 脚本只做结构升级、不动业务数据；执行前建议先 `scripts\export-db.ps1` 备份。

服务器上**推荐交给发版脚本自动执行**（`scripts\push-update.ps1` 会把 `database/migrations` 一起上传，
在「重启服务之前」调用 `deploy/apply-migrations.sh` 按顺序执行未执行的迁移，执行前自动 `mysqldump` 备份）：

```powershell
scripts\push-update.ps1 -Server <IP> -Key <密钥>              # 默认自动迁移
scripts\push-update.ps1 -Server <IP> -Key <密钥> -SkipMigrations  # 本次不动数据库结构
```

也可以登录服务器手工跑（同样带备份与 `schema_migrations` 记录，可重复执行）：

```bash
bash /root/apply-migrations.sh /opt/fantasy/migrations --dry-run   # 只看待执行
bash /root/apply-migrations.sh /opt/fantasy/migrations             # 执行 + 自动备份
```

> 为什么必须做这一步：发版只覆盖 jar 和前端，**不会**改数据库结构；
> 新代码读到库里不存在的新字段就会 `Unknown column 'xxx'`，前端表现为「服务器开小差了，请稍后再试」。

| 迁移文件 | 作用 | 引入版本 |
| --- | --- | --- |
| `20261031-vip-order-trade-no.sql` | `t_vip_order` 增加 `trade_no`（支付宝 trade_no / 微信 transaction_id），用于回调幂等与对账 | 支付通道接入 |
| `20261101-coin-wallet.sql` | 星币体系：新增 `t_wallet`、`t_wallet_tx`、`t_coin_order` 三张表；钱包余额与流水同事务 | 星币钱包 |
| `20261102-svc01-03-11-new-tables.sql` | SVC-01/03/11 新增 5 张表：`t_play_progress`、`t_play_download_record`、`t_user_third_account`、`t_audit_log`、`t_sign_in_record`（纯新增表，可重复执行；服务启动时也会自动建） | 播放/账户/消息服务需求落地 |
| `20261102-follow-message.sql` | 关注与私信：新增 `t_user_follow`、`t_social_message` 两张表 | 好友与私信 |
| `20261102-svc04-playlist-favorite.sql` | 新增 `pl_playlist_favorite` 歌单收藏关系；`t_playlist` 增加 `favorite_count`（并回填）。歌单歌曲排序用已有的 `t_playlist_song.sort_order`，只补接口不改表 | SVC-04 歌单与收藏服务 |
| `20261102-svc02-catalog.sql` | 新增曲库后台 7 张表：`cre_singer_info`、`music_category`、`music_album`、`music_song`（含 `review_status` / `publish_status`）、`music_lyric`、`music_song_tag`、`music_song_audit`。music-service 首次启动会自动把 `catalog.json` 的 69 首演示曲库导入（APPROVED + PUBLISHED） | SVC-02 曲库内容服务 |
| `20261103-user-no.sql` | `t_user` 增加 `user_no`（对外 8 位数字用户 ID，唯一索引 `uk_user_no`），存量用户按「10000000 + id」补号 | 按 ID / 用户名搜人 |
| `20261104-svc02-vip-only.sql` | `music_song` 增加 `vip_only`（VIP 专属），纳入发布时的 Redis 索引同步；存量 4 首由 music-service 启动时按 `catalog.json` 的 `vipOnly` 自动回填 | SVC-02 曲库内容服务 |
| `20261104-listen-room.sql` | 一起听歌：新增 `t_listen_room`（房间号/房主/当前歌曲/播放进度）、`t_listen_room_member`（成员与会话心跳）、`t_listen_room_event`（JOIN/LEAVE/SONG/INVITE/CLOSE 事件，用于「好友进来」提示）。纯新增表，可重复执行 | 一起听歌房间 |
| `20261105-password-set.sql` | `t_user` 增加 `password_set`（是否设置过登录密码）：短信/邮箱验证码**自动建号**为 0，此时「隐私与安全」允许免原密码设置一次密码；存量只按 `username = 'u' + phone` 保守回填，邮箱建号的存量账号用「忘记密码」重置或按用户名单独标记 | 账户与鉴权 |
| `20261106-singer-user.sql` | `cre_singer_info` 增加 `user_id`（指向 `t_user.id`，唯一索引 `uk_user_id`）：歌手就是平台用户，开通音乐人身份后绑定自己的歌手资料；存量演示歌手保持 `NULL`（纯曲库实体） | 创作者中心（音乐人身份） |
| `20261107-report.sql` | 新增 `t_report` 内容举报工单（歌曲/评论/用户三类对象，`status` 待处理/已受理/已驳回，处理结果通过站内通知反馈举报人）。纯新增表，可重复执行；library-service 启动时也会自动建 | SRS SOC-05 提交举报 / ADM-06 举报处理 |
| `20261108-song-level-purchase.sql` | 四档收听级别 + 收费单曲：`music_song` 增加 `song_level`（0 免费/1 会员/2 超级会员/3 收费单曲）与 `price_coin`（星币），存量 `vip_only=1` 回填为 1；新增 `t_song_purchase` 购买记录（同一用户同一首歌唯一）。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS VIP-02 / VIP-03 |
| `20261109-tip.sql` | 新增 `t_tip` 打赏歌手记录（打赏人 / 歌手 / 可选歌曲 / 星币数 / 留言 / 钱包流水号）；打赏用星币结算，歌手收益在创作者看板汇总。纯新增表，可重复执行 | SRS SET-01 打赏歌手 |
| `20261110-income-settlement.sql` | 收益结算与提现：新增 `t_singer_income`（打赏 / 收费单曲分成入账，PENDING→SETTLED→WITHDRAWN，含账期与结算批次）与 `t_withdraw_apply`（三档 1000/5000/10000 星币 → 7/40/90 元，PENDING/PAID/REJECTED）。纯新增表，可重复执行 | SRS SET-02 收益提现 / SET-03 收益分成结算 |
| `20261111-ad.sql` | 广告投放与看广告免费听：新增 `t_ad_material`（标题/广告主/素材/时长/权重/状态）与 `t_ad_view_record`（观看秒数、解锁过期时间，同歌每日 3 次由按天统计保证）。纯新增表，可重复执行 | SRS ADM-05 广告发布 / VIP-05 看广告免费听 |
| `20261112-moment-promotion.sql` | 歌手动态与推广委托：新增 `t_moment`（正文 ≤1000 字、最多 9 图、可关联自己的作品、逻辑删除）与 `t_promotion_apply`（预算 ≥100 星币、PENDING/APPROVED/REJECTED、驳回退款）。纯新增表，可重复执行 | SRS CRE-05 发布动态 / CRE-06 委托平台进行宣传 |
| `20261113-report-achievement.sql` | 听歌报告与成就：新增 `t_achievement`（口径 + 门槛，附带 7 条成就种子）与 `t_user_achievement`（用户解锁记录，`user_id + achievement_id` 唯一）；周报由 `t_play_history` 实时聚合，不落报表 | SRS REC-03 听歌报告 / REC-04 查看听歌成就 |
| `20261114-platform-dashboard.sql` | 平台经营看板：新增 `t_stat_daily` 日统计快照（新增/活跃用户、播放次数、充值收入、会员收入、打赏星币、单曲成交，`stat_date` 唯一）；打开看板或手动刷新时 upsert 当天一行，趋势读最近 7 天 | SRS ADM-01 平台数据看板 |
| `20261115-sensitive-antifraud.sql` | 敏感词与播放防刷：新增 `t_sensitive_word`（词库，含 3 条初始词）与 `t_sensitive_hit`（命中留痕：用户/场景/命中词/内容片段）；播放防刷用 Redis 去重键（同用户同歌 5 分钟只计一次） | SRS BR-08 敏感词过滤 / BR-15 播放量防刷 |
| `20261116-signin-calendar.sql` | 每日签到补风控与对账字段：`t_sign_in_record` 增加 `sign_ip`（签到来源 IP）与 `reward_trans_no`（奖励流水号 = `t_wallet_tx.biz_no`，无奖励为 NULL）；`reward_coins` 注释改为「基础奖励 + 连续签到达标奖励」。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS 2.12 UC-MSG-02 每日签到 |
| `20261117-recommend-insight.sql` | SVC-10 推荐与听歌报告补 3 张表：`rec_user_preference`（曲风偏好快照）、`rec_recommend_record`（曝光/点击回写，用于算 CTR）、`rec_listen_report`（周报快照，支持往期）。成就沿用已有 `t_achievement` / `t_user_achievement` | SVC-10 推荐与听歌报告服务 |
| `20261117-song-ai-audit.sql` | 歌曲 AI 审核记录：新增 `music_song_ai_audit`（提交审核时自动写入 level/reason/命中词/转写文本/模型/耗时，按 song_id + create_time 建索引）；歌曲删除时级联清理。提交审核后按结果自动处置：SAFE 自动通过并发布、VIOLATION 自动打回并通知音乐人、其余转人工审核 | SRS CRE-02 / 平台审核 |
| `20261118-svc06-08-09-gaps.sql` | SVC-06/08/09 补齐：新增 `t_pay_refund`（充值退款单：退款单号/原订单/渠道/金额/扣回星币/状态/渠道退款单号/管理员代退）与 `t_social_session`（私信会话：最后一条摘要/未读/置顶/免打扰，`user_id + peer_id` 唯一）；`t_listen_room` 增加 `member_limit`（房主可调 2~12 人）。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SVC-06 退款与对账 / SVC-08 会话表 / SVC-09 人数控制 |
| `20261119-vip-svip-tier.sql` | VIP 分级：`t_vip_order` 增加 `tier`（VIP/SVIP，历史订单回填 VIP）；`t_user.vip_type` 注释扩展为 `NORMAL/EXPERIENCE/VIP/SVIP`。用户不新增字段，等级由 `vip_type` 推导；播放/下载按 1=普通、2=超级放行，SVIP 专属曲目 `song_level=2` | VIP 普通/超级分级与头像挂件 |
| `20261120-srs-2-9-2-12-gaps.sql` | SRS 2.9 / 2.12 补齐：`t_notification` 增加 `is_deleted`（消息逻辑删除）；`music_song` 增加 `free_trial_seconds`（按歌试听时长，默认 30 秒）；`t_promotion_apply` 增加 `start_date` / `end_date`（推广投放起止日期）。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS 2.9 创作者中心 / 2.12 消息与签到 |
| `20261121-srs-2-11-ops-part1.sql` | SRS 2.11 运营管理（第一批）：`music_song` 增加 `freeze_status` / `freeze_reason` / `freeze_time` / `freeze_by`（歌曲冻结）；新增 `t_user_ban_record`（用户封禁 / 解封记录：操作人、动作、天数、原因）。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS ADM-02 歌曲冻结 / ADM-03 用户冻结记录 |
| `20261122-srs-2-11-ads.sql` | SRS ADM-05 广告投放：`t_ad_material` 增加 `ad_type`（REWARD/BANNER/SPLASH）、`budget_coin`（投放预算）、`start_time` / `end_time`（投放周期）。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS ADM-05 广告发布 |
| `20261123-srs-2-11-notice.sql` | SRS ADM-04 信息推送：新增 `t_notice`（标题 / 内容 / 类型 / 目标群体 / 指定用户 / 状态 / 有效期 / 送达人数），支持草稿、编辑、发布。纯新增表，可重复执行 | SRS ADM-04 信息推送发布 |
| `20261124-srs-2-10-gifts.sql` | SRS SET-01 打赏：新增 `t_gift` 礼物目录（星光 / 音符 / 麦克风 / 皇冠 / 火箭，可后台维护）与种子数据；`t_tip` 增加 `gift_id` / `gift_name` / `quantity`。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS SET-01 打赏歌手 |
| `20261125-srs-2-9-language.sql` | SRS CRE-02 作品属性：`music_song` 增加 `language`（语种：中文 / 英文 / 日文 / 韩文 / 其他），随作品保存与查询返回。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS 2.9 创作者中心（作品语种） |
| `20261126-srs-2-12-notice-recall.sql` | SRS ADM-04 公告撤回：`t_notification` 增加 `notice_id`（关联 `t_notice`），公告撤回时按 `notice_id` 将该公告已投递的消息标记为「已撤回」。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS 2.12 消息中心 / ADM-04 信息推送 |
| `20261127-srs-2-10-share-rule.sql` | SRS SET-03 分成结算：新增 `t_share_rule` 分成规则（打赏 / 购曲 / 会员费 / 广告，默认 50/70/50/50，后台可改）；`t_singer_income` 增加 `remark`（会员收听占比 / 广告播放占比口径），扩展 `biz_type` 注释。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS SET-03 收益分成结算 |
| `20261128-srs-2-9-moment-video.sql` | SRS CRE-05 视频动态：`t_moment.content` 收敛到 500 字并注释同步；新增 `media_type`（IMAGE / VIDEO）与 `video_url`（视频地址，VIDEO 必填）。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS CRE-05 发布动态（图文 / 视频） |
| `20261129-srs-2-11-report-verify-merge.sql` | SRS ADM-06 举报处理：`t_report` 状态扩展 `VERIFYING`（核实中）/ `MERGED`（已合并），新增 `merge_into_id` 记录并入的主工单。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS ADM-06 举报处理（核实 / 合并） |
| `20261130-reward-account.sql` | SRS 2.12 / SET-02 收益独立记账：新增签到收益账户 `t_reward_account`（余额 / 累计获得）与流水 `t_reward_tx`（签到入账 / 提现扣减）；`t_coin_order` 增加 `account_type`（WALLET 星币钱包 / REWARD 签到收益）。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | 签到收益与提现和星币钱包分离 |
| `20261130-singer-follow.sql` | 音乐人主页关注：新增 `cre_singer_follow`（`user_id` + `singer_id` 唯一键，关注关系幂等），粉丝数累计在 `cre_singer_info.follower_count`。纯新增表，可重复执行（服务启动时也会自动建） | 音乐人主页关注歌手 |
| `20261206-singer-follow-unify.sql` | 关注歌手与关注账号统一：为历史 `cre_singer_follow` 中绑定平台账号的歌手补一条 `t_user_follow`，同一个人不再在两套表里各存一份。`INSERT IGNORE` + 唯一键，可重复执行 | 关注列表不再出现同名两行 |
| `20261201-tip-gift-message.sql` | SRS SET-01 送礼播报：`t_tip` 增加 `from_user_name`（送礼人昵称快照）、`reply_content` / `reply_by` / `reply_by_name` / `reply_time`（歌手或送礼人的感谢回复），并加 `idx_time` 支持全站播报查询。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | 送礼播报与感谢回复 |
| `20261202-ad-video-stats.sql` | SRS ADM-05 广告视频与播放统计：`t_ad_material` 增加 `video_url`（后台本地上传广告视频）；新增 `t_ad_play_record`（每次播放记尝试，`counted=1` 表示满 15 秒的有效播放），用于广告数据面板与每周均衡投放。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | 广告视频、有效播放统计与每周均衡 |
| `20261203-report-evidence.sql` | SRS SOC-05 举报举证：`t_report` 增加 `evidence_urls`（最多 3 张截图，逗号分隔）。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | 举报举证材料 |
| `20261204-notification-recall.sql` | SRS MSG-01 单条消息撤回：`t_notification` 增加 `is_recalled` 与 `recall_time`。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | 消息单条撤回 |
| `20261205-ad-click.sql` | SRS ADM-05 广告点击统计：新增 `t_ad_click_record`（广告/用户/歌曲/时间），广告数据面板据此计算点击与 CTR。纯新增表，可重复执行 | 广告点击与 CTR 统计 |
| `20261206-srs-2-3-2-5-gaps.sql` | SRS 2.3~2.5 差异补齐：`t_user` 增加 `token_version`（改密后旧令牌失效）、`real_name`/`id_card_no_enc`（轻量实名，证件号 AES 加密）与 `idx_nickname`（昵称唯一校验）；`t_user_settings` 增加 `preferred_quality`（音质偏好）；`t_user_third_account` 增加 `account_no_hash` 并改为每渠道唯一（`uk_user_channel`），收款账号 AES 加密；`t_favorite` 增加 `source_scene`；`t_user_dislike` 增加 `scope`/`expire_time`；`t_playlist` 增加 `tags` 与 `uk_user_name`（同名唯一）；新增 `t_play_record` 播放流水。ALTER 不幂等，请用 `scripts\apply-migrations.ps1` 执行 | SRS 2.3 账号与权限 / 2.4 检索与播放 / 2.5 收藏与歌单 |

执行完再更新中央建库脚本：`scripts\export-db.ps1 -SchemaOnly`（本机 DB 要先同步执行同一份迁移）。

