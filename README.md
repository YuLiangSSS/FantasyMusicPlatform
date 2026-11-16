# 幻乐 Fantasy Music

> 在星海里，听见整个宇宙的声音。

「幻乐」是一个基于 **Nacos + Spring Cloud 微服务 + MySQL + Redis** 的沉浸式音乐平台：
曲库信息全部存放在 Redis，用户与歌单关系数据存放在 MySQL，网关统一做 JWT 鉴权；
前端使用 Vue 3 打造深空视觉风格（星空 Canvas、星球地平线、流光极光、黑胶唱片播放器、LRC 滚动歌词）。

![首页](assets/screenshots/home.jpg)

---

## 界面预览

| 沉浸式播放器（黑胶 + 滚动歌词） | 搜索（中文 / 拼音 / 首字母） |
| --- | --- |
| ![播放器](assets/screenshots/player.jpg) | ![搜索](assets/screenshots/search.jpg) |

| 我的音乐 / 歌单 | 歌单详情 |
| --- | --- |
| ![我的音乐](assets/screenshots/library.jpg) | ![歌单详情](assets/screenshots/playlist.jpg) |

| 音乐人主页 | 登录页 |
| --- | --- |
| ![音乐人](assets/screenshots/artist.jpg) | ![登录](assets/screenshots/login.jpg) |

### 手机 App

| 连接服务器 | 全屏播放器 |
| --- | --- |
| ![移动端连接](assets/screenshots/mobile-setup.jpg) | ![移动端播放器](assets/screenshots/mobile-player.jpg) |

---

## 一、当前完成的功能

| Feature | Story | 完成情况 |
| --- | --- | --- |
| 用户账户管理系统 | 注册&登录 · 手机号/邮箱验证码登录 · 个人资料管理 · 隐私安全管理 · 消息接收管理 · 第三方收款账户绑定 | ✅ 完成（通知偏好已联动消息中心） |
| 音乐探索与搜索系统 | 热门推荐&新歌首发 · 搜索功能 · 猜你喜欢 · 不感兴趣 · 卡片试听 | ✅ **整个 Feature 完成** |
| 沉浸式音乐播放器 | 播放流程控制 · 滚动歌词 · 播放权益判定与试听签发 · 播放进度持久化 | ✅ **整个 Feature 完成** |
| 用户收藏&歌单管理 | 收藏音乐 · 歌单管理 | ✅ **整个 Feature 完成** |
| 高级音频管理功能 | 定时关闭 · 迷你播放条 · 本地音乐导入 · 下载记录与离线有效期 | ✅ **整个 Feature 完成** |
| VIP会员与支付体系 | 普通 VIP / 超级 SVIP 两级套餐 · 分级曲库与下载权益 · 头像挂件 · VIP 身份展示与鉴权 · 体验卡 · 过期续费提醒 | ✅ 完成（模拟支付，不接真实支付接口） |
| 歌曲论坛 | 查看&发表评论 · 楼中楼回复 · 点赞 · 热门讨论 · 点昵称看用户主页 | ✅ 完成（进入「音乐社区与互动」Feature，其余社区能力待后续） |
| 移动端容器与局域网接入 | App 容器搭建 · 服务器连接 | ✅ 完成（构建平台专属手机应用 Epic） |
| 签名打包与移动端体验 | 签名与 APK 打包 · UI 与交互适配 | ✅ 完成（构建平台专属手机应用 Epic） |

具体能力：

- **账户体系**：注册、登录（用户名/邮箱/手机号密码、手机号短信验证码、邮箱验证码）、找回密码、JWT 鉴权、登出黑名单、个人资料编辑、头像上传
- **VIP 会员与星币支付**：普通 VIP / 超级 SVIP 两级会员，每级 4 档套餐（7/30/90/365 天）——普通 VIP 600 / 1800 / 4500 / 16800 星币，超级 SVIP 1200 / 3000 / 7800 / 25800 星币；星币支付三步弹窗（选套餐 → 订单 + 应付星币 → 确认支付即开通，余额不足时点支付再提示充值并给出差额）、订单记录（含 tier）、到期时间与剩余天数、分级铭牌（VIP 金色 / SVIP 紫金）、**按等级自动佩戴头像挂件**（VIP 鎏金星环 / SVIP 极光幻境动态特效）、VIP 过期自动弹窗询问续费、新用户注册赠送 3 天体验 VIP；VIP 升级 SVIP 时剩余天数按 1:1 折算，SVIP 生效期间暂不允许购买普通 VIP；支付为课程演示的模拟通道，不产生真实扣费；**模拟充值只在 dev 生效**（prod 启动后自动关闭，必须配置支付宝），充值接口必须显式指定支付方式，支付宝回调会校验 `app_id` 与实付金额
- **内测演示通道**：内测账号（role=TESTER）在个人主页最下方显示「VIP 续费测试」面板，可免费续费任意天数（1~3650 天），并可一键模拟 VIP 过期以验收全局过期提醒与续费引导流程
- **歌曲论坛**：歌曲维度评论区（帖子列表 / 最新·最热排序 / 500 字编辑器 / 点赞 / 楼中楼回复 / 删除自己的评论 / 热门讨论歌曲入口），全屏播放器与顶部导航均可进入；评论者昵称与头像按用户 ID 批量补全；点评论人昵称 / 头像（含楼中楼作者与「回复 @某人」）直接进入该用户主页
- **用户主页（`/user/:id`）**：评论区点昵称 / 头像进入的独立主页——资料头部含头像（VIP/SVIP 挂件）、昵称与会员铭牌、角色标签、用户名、对外 8 位 ID、签名、加入时间、关注 / 粉丝 / 好友数；非本人可直接关注 / 取消关注，点「私信」跳好友与私信页并直接打开与 TA 的会话，本人则给「进入个人中心」入口。音乐人额外展示音乐人资料卡（艺名、曲风、地区、简介、作品 / 专辑 / 粉丝数 + 进入音乐人主页）。下方「TA 的动态」时间轴把 **加入幻乐 / 成为音乐人 / 发布新歌 / 发布动态 / 发表乐评** 合并后按时间倒序，支持作品 / 动态 / 乐评筛选，作品与乐评卡片可直接点进歌曲页。接口：`GET /api/music/users/{userId}/activities`（音乐人资料 + 已发布作品 + 动态，公开）、`GET /api/library/comments/user/{userId}`（最近乐评 + 歌曲标题封面）、`GET /api/user/social/stats/{targetId}`（公开社交计数与「我与他的关系」，不含手机号 / 邮箱）
- **敏感词过滤与播放量防刷（SRS BR-08 / BR-15）**：新增 t_sensitive_word 词库与 t_sensitive_hit 命中留痕，后台「敏感词」页（/admin/sensitive）可增删词条、查看命中记录；**评论、私信、动态、昵称/简介**写入前统一过词库（匹配前做归一化，忽略空格/符号，「敏 感 词」这类绕过写法同样命中），命中即拒绝并留痕（留痕用独立事务，不会被业务回滚冲掉）。播放量防刷：同用户同歌 **5 分钟内重复上报只计一次**（Redis 去重键 fantasy:music:play:dedup:{userId}:{songId}），单用户每分钟上报超过 60 次会记入风控集合 fantasy:music:risk:users 供排查
- **AI 内容安全复核（第二道防线，`fantasy-ai-service` :8084）**：敏感词库之后再用大模型复核评论内容，专抓谐音、拆字、符号插入、变体辱骂和「加微信代刷」这类导流（词库抓不到的）。接入的是 **OpenAI 兼容协议**，默认火山方舟（`https://ark.cn-beijing.volces.com/api/v3`），换成 DeepSeek 只改 `base-url` + `model` 两行。密钥优先级：`fantasy.ai.api-key` → 环境变量 `ARK_API_KEY` / `DEEPSEEK_API_KEY` → 本地 `.tools/ai-key.txt`（已 gitignore）。**默认异步复核**（`fantasy.ai.moderation.mode=ASYNC`）：用户发布零等待，命中违规写日志；改成 `SYNC` 则直接拒绝发布（会多等 1~4 秒）。模型未开通、超时、服务挂掉一律 **fail-open 放行** + 连续失败熔断 60 秒，绝不影响发评论。接口：`GET /api/ai/health`（是否配置/模型）、`POST /api/ai/moderate`
- **AI 歌曲审核与歌词生成（`fantasy-ai-service`）**：音乐人点「提交审核」后**后端自动调用 AI 审核**（不需要手动点审核按钮）：先查敏感词库（歌名 / 歌词 / 音频转写文本），配置了语音识别时把音频转成文字一起查（OpenAI Whisper 兼容 `POST {AI_STT_BASE_URL}/audio/transcriptions`），再交给大模型做语义复核（谐音、变体、导流），结果写入 `music_song_ai_audit`；后台「曲库内容」列表直接显示 **AI 审核** 列（通过 / 疑似 / 违规 / 已跳过），点「记录」能看到每次审核的原因、命中词、转写文本、模型与耗时。**审核结果自动执行，不需要管理员二次操作**：`SAFE` 提交后立即自动审核通过并发布上线；`VIOLATION` 立即自动打回，并通过站内通知把违规原因（含命中词）告知音乐人，可修改后重新提交；`SUSPECT` / `SKIPPED` / AI 不可用时保留待审核，由管理员在后台人工复核。**审核前会先探测音频能否播放**：文件不存在、0 字节、加密格式（如 QQ 音乐 `.mgg` 直接改名 `.ogg`）或浏览器不支持的容器一律打回并通知音乐人重新上传，不再进入 AI 审核；管理员人工通过 / 发布同样会被拦截。探测地址可通过 `FANTASY_MEDIA_UPLOAD_BASE_URL`（上传文件，默认网关 8080）、`FANTASY_MEDIA_ASSET_BASE_URL` / `FANTASY_MEDIA_ASSET_DIR`（内置 `/audio/**`，默认 `5173` / `frontend/public`）配置。AI 未配置/超时/宕机一律 fail-open，记录为 SKIPPED 或不写记录，不影响发歌。**AI 生成歌词**：按歌名 / 曲风 / 情绪生成 LRC 歌词填入歌词框并随歌曲保存（`POST /api/ai/lyrics`），未配置大模型时后端用模板兜底，演示环境也能用。配置：`AI_BASE_URL` / `ARK_API_KEY`（或 `.tools/ai-key.txt`）/ `AI_MODEL`；语音识别 `AI_STT_ENABLED=true` + `AI_STT_BASE_URL` / `AI_STT_API_KEY` / `AI_STT_MODEL`（如 `whisper-1`）；音频下载入口 `AI_MEDIA_BASE_URL`（默认本机网关），敏感词库地址 `AI_LIBRARY_BASE_URL`。**本机已按 DeepSeek 配置**：密钥写在 `.tools/ai-key.txt`、模型参数写在 `.tools/ai-env.txt`（`AI_BASE_URL=https://api.deepseek.com`、`AI_MODEL=deepseek-chat`，两者都在 `.gitignore` 里），`start-backend.ps1` / `start-dev.ps1` 启动时会自动加载；DeepSeek 没有语音识别接口，音频转写仍需另配 Whisper 兼容服务（不配时按「标题 + 歌词」审核）。
- **平台经营数据看板（SRS ADM-01）**：后台新增「经营看板」页（/admin/dashboard）——今日收入（充值 + 会员）、今日新增/活跃用户、今日播放与收费单曲成交、待处理工单数；**新增「收入构成」栏目**：会员收入 / 星币充值 / 打赏收入 / 单曲购买 / 广告收入五类的金额与占比（带占比进度条），可切换**今日 / 近 7 天 / 近 30 天 / 近 1 年**，并支持**流水 / 平台净收入**双口径切换（净收入 = 会员+充值+打赏 50%+购曲 30%+广告 50%），接口 `GET /api/user/admin/dashboard/revenue?range=today|7d|30d|1y`（星币按 100:1 折算为元）；累计经营数据（用户总数、VIP 用户、累计播放、累计充值/会员收入、累计打赏、单曲成交、已发布歌曲与歌手）；**趋势支持近 7 / 30 / 90 天切换**并可按当前区间**导出 CSV**（今日、累计、收入构成、趋势明细，带 BOM 可直接用 Excel 打开）；工单待办直达各后台页；近 7 天热门歌曲。**新增「播放质量」栏目**：按当前区间展示总播放、有效播放（播放时长 ≥30 秒）、完播次数与有效播放率 / 完播率（`GET /api/user/admin/dashboard/play-quality?days=7|30|90`）。每次打开自动 upsert 当天快照到 t_stat_daily（另有「刷新今日快照」按钮），趋势直接读快照，避免每次聚合流水表
- **听歌报告与成就（SRS REC-03 / REC-04）**：新增「听歌报告」页（/report，顶部用户菜单进入）——最近 7 天收听时长 / 播放次数 / 完整听完 / 去重歌曲与歌手、7 日柱状分布、常听曲风 / 歌手 / 单曲 Top5；周报会自动**落库快照**（`rec_listen_report`），页面下方可看「往期周报」，另有每日 03:20 / 每周一 04:10 的定时任务补算。成就墙含 7 个成就（首次播放、100 次播放、600 分钟、5 种曲风、10 位歌手、20 首收藏、10 条乐评），按 `t_achievement.metric` 口径统计、达标自动解锁写入 `t_user_achievement`（唯一索引防重复），未解锁展示进度条
- **推荐效果回写与偏好画像（SVC-10）**：首页「猜你喜欢」展示一批就上报曝光（`POST /api/library/recommend/exposure`，返回 batchId），点击/播放回写 `POST /api/library/recommend/click`，后台「推荐效果」页（`/admin/recommend`）可按近 7/30 天看曝光 / 点击 / CTR / 直接点播与单曲明细（**CTR 只统计真实曝光行**，用户绕过推荐直接点播单独计入 `directClicks`，不会虚增曝光），同页还有当前账号的偏好画像；用户曲风偏好按「播放 1 分 / 收藏 3 分、近 30 天」计算并落库 `rec_user_preference`（每日 03:20 定时重算，`GET /api/library/recommend/preference` 可查），「猜你喜欢」召回时优先使用该偏好画像
- **歌手动态与推广委托（SRS CRE-05 / CRE-06）**：创作者中心可发布**图文 / 视频动态**（正文 ≤500 字、最多 9 张图、**图片全部从本机选择上传**——多选后逐张走 `POST /api/user/uploads/image?kind=moment` 落到 `uploads/creator/moment/`，上传完成即可预览与移除；视频动态先上传 MP4 / WebM / MOV / M4V / OGV 文件 ≤ 200MB，走 `POST /api/user/uploads/video`，发布后前台用原生播放器展示），可关联自己的作品；前台歌手主页新增「动态」区块（图片九宫格 / 视频播放器 + 关联歌曲一键播放），GET /api/music/moments 提供全站动态流；动态支持删除（逻辑删除）。推广委托：歌手选一首自己的作品、填写预算（**≥500 星币**）与投放起止日期提交，**同一时间最多 3 个进行中的委托**；提交时经钱包内部接口扣预算，后台「推广审核」页（/admin/promotions）可通过或**驳回并原路退款**，创作者中心可查看委托状态与审核备注
- **广告投放与看广告免费听（SRS ADM-05 / VIP-05）**：后台「广告管理」（/admin/ads）可新建/编辑/停用/删除广告素材（标题、广告主、**素材图从本机上传**、**广告视频从本机上传**（`kind=admin-ad`，落 `uploads/admin/ad-video/`，播放页优先播放视频）、跳转地址、观看时长、权重、**广告类型（激励视频 / Banner / 开屏）**、**投放预算**（按每次有效播放 1 星币计，0=不限）与**投放起止时间**），列表展示累计观看与有效播放，并可按投放期与预算控制是否继续投放；前台**VIP/SVIP 会员歌曲**支持「看广告免费听」——**全屏播放器与歌曲页**均有入口，点击后进入**全屏广告界面**（右上角退出按钮，旁边显示「离领取免听奖励还有 x 秒」的 15 秒倒计时）**观看满 15 秒才可领取奖励**（解锁后该歌 1 小时内完整播放，同歌每天最多 3 次），未满 15 秒点退出会弹「未满 15 秒无法领取奖励，确认退出吗？」确认框，可「取消继续观看」或「仍要退出」；**收费单曲不参与广告解锁，只能购买**。会员/收费歌曲试听到点停止后，再点播放会弹出权益提示：会员歌曲可「开通 VIP/SVIP」或「看广告解锁」，收费单曲只提示「去购买单曲」。**广告播放统计**：新增 `t_ad_play_record`，每次播放记一次尝试、**满 15 秒才计一次有效播放**；后台新增独立「广告数据」页（/admin/ad-stats）展示每条广告的本周/累计有效播放、尝试次数、平均观看时长与完播率（`GET /api/music/admin/ads/stats`）；多广告轮播时**优先视频广告、按本周有效播放量最少优先 + 同档随机**，让每周播放量尽量均衡。广告数据面板新增点击与 CTR 统计（点击详情按钮先上报 `POST /api/music/ads/click` 再打开跳转链接）。**首页广告位**：首页聚合区展示当前可投放在架广告（`GET /api/music/ads/list`，公开，未登录也可见）
- **收益结算与提现（SRS SET-02 / SET-03）**：打赏与收费单曲分成按 `t_share_rule` 配置的比例实时写入收益账单 t_singer_income（PENDING，默认打赏 50%、购曲 70%，后台「提现审核 → 收益分成规则」可改，0~100 校验）；会员费与广告收入在月度结算时按「会员收听 / 全站播放」占比平分给歌手（会员收听 = 当月有已支付会员订单的用户产生的播放，广告收入按每条**有效播放（满 15 秒）0.1 元（10 星币）**折算），后台可先「结算预览」查看会员费收入池、广告分成池与每位歌手的分成明细（`GET /api/music/admin/settlement/preview`），再按账期执行结算（`POST /api/music/admin/settlement/run`，重复执行幂等，已生成过的会员 / 广告分成不会重复入账）把该账期置为 SETTLED，**只有已结算收益可提现**；提现固定三档 1000 / 5000 / 10000 星币（≈ 7 / 40 / 90 元），**申请时必须使用个人中心已绑定的收款账户**（后端通过用户服务内部接口校验账户归属，未绑定直接提示去绑定），申请即占用额度（t_withdraw_apply PENDING），后台打款转 PAID 并把对应收益转 WITHDRAWN（金额大于单笔账单时自动拆分差额回已结算，避免多扣），驳回转 REJECTED 释放额度。创作者中心新增「收益与提现」区块：累计 / 待结算 / 已结算 / 可提现 / 已提现、收益账单与提现记录，提现弹窗直接选择已绑定账户，可提现不足一个档位时按钮置灰
- **四档收听级别与收费单曲（SRS VIP-02 / VIP-03）**：歌曲按 song_level 分四档——0 免费、1 会员、2 超级会员、3 收费单曲（后台「曲库内容」与创作者中心都能选级别，收费单曲必须设价格）；**每首歌可单独设置试听时长（默认 30 秒，范围 5~300 秒）**；播放权益由 POST /api/music/songs/{id}/play 统一下发：普通 VIP 可完整播放 1 级会员歌，2 级超级会员歌只给试听，SVIP 两级都可完整播放；非会员会员歌/未购买收费单曲按歌曲试听时长截断；POST /api/music/purchase/{songId} 用星币购买（曲库服务校验价格后调 user-service 内部接口扣费，钱包仍是唯一写入口），t_song_purchase 记录成交价与钱包流水号，重复购买直接返回已拥有、不重复扣币；已购歌曲可正常下载（未购下载返回 403）。顺带修复网关问题：**公开接口带合法 token 时也会转发签名身份头**，此前整段剥离导致 VIP 用户播放会员歌曲同样只拿到试听片段
- **打赏歌手（SRS SET-01）**：歌手主页新增「打赏」入口，从**礼物目录**（星光 10 / 音符 50 / 麦克风 100 / 皇冠 520 / 火箭 1314 星币，t_gift 可后台维护）中选择礼物并填写数量（1~99），总价 = 单价 × 数量，可附 200 字留言；打赏用星币结算（POST /api/music/tips 校验歌手与礼物后调 user-service 内部接口扣费，钱包仍是唯一写入口），写入 t_tip（gift_id / gift_name / quantity / 钱包流水号，可逐笔对账）；不能打赏自己、余额不足返回 1006、单次上限 10 万星币；**打赏收入按 50% 计入歌手收益账单**；歌手主页展示累计收到打赏，创作者中心看板新增「打赏收入」卡片（income.tipTotal）；**新增送礼播报**：打赏后歌手主页出现公开的「谁送了什么」播报（送礼人昵称、歌手、礼物 ×数量、留言、时间，`GET /api/music/gifts/feed` 公开，未登录访客也能看，每 10 秒自动刷新）；**只有歌手本人可回复感谢**（`POST /api/music/tips/{id}/reply`，1~500 字，回复文案默认「感谢某某老板送来的某某礼物，祝老板听歌愉快、天天开心！」，可修改，回复公开显示在播报里；送礼人、其他人调用一律返回 403，播报接口的 `canReply` 也只有歌手本人为 `true`，前端据此决定是否显示按钮）；播报新增**飘屏入场动画**与按送礼星币聚合的**送礼榜 Top 3**
- **关注歌手**：音乐人主页（`/artist/:id`）「播放热门」旁边新增「关注 / 已关注」按钮——未登录点击提示先登录；点击后按钮切为「已关注」并即时回填粉丝数，刷新后状态保持；再次点击可取消关注。关注关系独立成表 `cre_singer_follow`（`user_id` + `singer_id` 唯一键，天然幂等，重复点击不会重复加粉丝），粉丝数落在 `cre_singer_info.follower_count` 并同步 Redis 歌手缓存（详情页读的就是缓存）。**音乐人就是多了歌手身份的平台账号：绑定账号的歌手（`cre_singer_info.user_id` 非空）关注时会同步往 `t_user_follow` 补一条账号关注，取关时一起清掉**，所以「关注歌手」和「关注这个人」是同一段关系，关注列表里同一个人不会出现两行；纯曲库歌手（`user_id` 为空）没有账号可关注，只写 `cre_singer_follow`。接口：`POST /api/music/artists/{id}/follow`、`DELETE /api/music/artists/{id}/follow`（均需登录，返回 `{ following, followerCount }`），`GET /api/music/artists/{id}` 在带 token 时额外返回 `following`（绑定账号的歌手，关注了账号也算已关注）。
- **关注 / 粉丝数字与列表**：个人中心名片把统计从「收藏 / 歌单 / 收录」扩到 5 项，新增 **关注**、**粉丝** 两个青色可点数字；点开弹出列表弹窗，可在「关注 / 粉丝」两个 tab 间切换，条目展示头像、昵称、VIP 铭牌、好友标记、`@用户名 · ID`，可直接关注 / 取关，点昵称进入对方主页。**「关注」tab 里分两组：上面是关注的歌手（头像 / 名称 / 风格 / 粉丝数，可直接「已关注」取消，点名称进歌手主页），下面是关注的用户**；**同一个人只出现一条**——若歌手绑定了平台账号，则以「用户」那一行为准并打上可点的「歌手」标记（点标记进歌手主页），歌手分组里不再重复，数字也只算一次。名片与用户主页的「关注」数字都是「关注的人 + 关注的歌手 − 重复计算的部分」（由 `/api/user/social/summary`、`/api/user/social/stats/{id}` 返回 `followingTotal`），和弹窗里的徽标一致——否则关注了歌手却显示 0 会让人以为没生效。用户主页（`/user/:id`）头部的关注 / 粉丝数字同样可点，看的是该用户的列表。接口：`GET /api/user/social/users/{userId}/following`、`GET /api/user/social/users/{userId}/followers`（需登录，`userId` 可以是自己；每项带 `following` 表示「我是否已关注 TA」，前端不用再逐条查关系）；关注歌手列表另走曲库服务 `GET /api/music/artists/following`（`userId` 不传就是当前登录用户，按关注时间倒序，最多 200 条，下架歌手不返回）。
- **内容举报（SRS SOC-05 / ADM-06）**：歌曲页可一键「举报歌曲」、每条他人评论可「举报」，选择原因（侵权 / 色情低俗 / 辱骂攻击 / 垃圾广告 / 违法违规 / 其他）并补充说明后提交，同一对象不会重复生成待处理工单、不能举报自己；后台新增「举报处理」页（/admin/reports，t_report 工单，按全部 / 待处理 / **核实中** / 已受理 / 已驳回 / **已合并** 筛选 + 待处理角标），除直接受理 / 驳回外，还可**标记核实中**（仅推进状态、不处置）与**合并处理**（把重复举报并入主工单 `merge_into_id`，被合并的举报人收到「已并入工单 #x 统一处理」通知）；受理或驳回后自动给举报人发站内通知并写审计日志；**受理时可选择处置动作**：仅记录 / 冻结被举报用户（可填天数）/ 冻结被举报歌曲（联动用户服务与曲库服务的内部接口），处置结果写入审计；GET /api/library/reports/mine 可查自己的举报处理进度
- **信息推送发布（SRS ADM-04）**：管理员在消息中心「发布公告」面板可填写标题 / 内容 / 公告类型，选择推送对象——**全体用户 / 普通用户 / 音乐创作者 / 指定用户（≤500 人）**，设置有效期；支持**保存草稿、再次编辑、发布与删除草稿**，发布时按目标群体展开投递并沿用消息通知偏好过滤，记录实际送达人数（t_notice 公告主表 + t_notification 收件箱），全部操作写审计日志。**此外后台新增独立「公告管理」页（/admin/notices）**：可按全部 / 草稿 / 已发布 / 已撤回筛选、关键字搜索，支持新建 / 编辑草稿 / 发布 / 撤回 / 删除草稿；**首页也会展示正在生效的已发布公告**（`GET /api/library/notices/active`，公开，未登录也可见，按公告本体读取、过滤有效期），首页顶部公告条可点击查看全部公告详情
- **本地音乐导入**：浏览器/App 内从本地选择音频文件（支持多选），解析「歌手 - 歌名」、时长与封面后写入 IndexedDB，仅保存在本机、不上传服务器；本地歌曲可正常播放、显示文件大小并支持删除；本地歌曲没有论坛、不加载歌词、不计入平台播放量
- **短信 / 邮箱快捷登录**：手机号或邮箱 + 6 位验证码登录 / 注册，未注册账号验证通过后自动建号；验证码 5 分钟有效、60 秒重发冷却、错 5 次失效，登录页与注册页均有独立入口
- **隐私与安全**：修改登录密码（原密码校验 + 二次确认；短信 / 邮箱验证码**自动建号的账号从未设置过密码，首次设置不需要原密码**）、验证码换绑手机号 / 邮箱（5 分钟有效、60 秒重发冷却、错 5 次失效），敏感字段不再通过资料接口直接修改
- **消息通知偏好**：评论/点赞/关注/私信/系统五类开关，首次访问自动建默认记录（全部开启），开关实时保存并支持一键全开/全关；消息中心发送前按接收人偏好过滤（点赞/回复静默、系统通知不投递，管理员待办除外）
- **消息中心（SRS MSG-01）**：互动/系统分类列表、未读数角标、单条与全部标记已读、平台公告查看；新增**删除单条消息**（逻辑删除，删除后不再出现在列表与未读数里，接口 `DELETE /api/library/notifications/{id}`）；**发送者可在 2 分钟内撤回单条消息**（管理员可撤回任意消息，`POST /api/library/notifications/{id}/recall`），撤回后内容显示为「该消息已撤回」；运营后台可**撤回已发布的平台公告**，撤回后该公告发出的消息在收件箱标记为「已撤回」并只读展示
- **每日签到**：个人中心 / 消息中心都能一键签到，每日基础 +5 星币、连续签到每满 5 天额外 +10 星币（奖励记入独立的签到收益账户 `t_reward_account`，流水 `t_reward_tx`，记录签到 IP 与奖励流水号便于风控对账）；`GET /api/user/signin/status` 返回本月签到日历、连续/累计天数、奖励预告与签到收益余额，`GET /api/user/signin/records` 查月度签到记录；唯一键防重复签到、无补签
- **签到收益与提现独立记账（SRS 2.12 / SET-02 / SET-03）**：签到奖励只进入签到收益账户（`t_reward_account` + `t_reward_tx`），**不再混入星币钱包**；`GET /api/user/reward-account` 查签到收益余额 / 累计获得 / 最近流水；提现只能从签到收益余额扣减（`POST /api/user/wallet/withdraw`，提现单 `t_coin_order.account_type=REWARD`），**必须先在个人中心绑定收款账户**（前端点击申请时先校验并滚动到绑定表单，后端同步拒绝未绑定用户），**起步 100 星币、且只能是 100 的整数倍**（100 星币 = 1 元），提交前弹出确认窗口并显示「X 星币 ≈ ¥Y」与到账渠道；**充值来的星币只能消费、不能提现**；歌手收益与提现仍走 `t_singer_income` / `t_withdraw_apply`（`accountType` 与钱包区分），三套账互不混用
- **播放权益判定与试听签发**：曲库支持 VIP 专属标记（4 首热门歌），非 VIP 播放时由后端判定并签发 30 秒试听片段，试听到点自动暂停并引导开通 VIP；试听边界不可通过「暂停再播 / 拖动进度条」绕过（到点后播放头钉在 30 秒处）；下载 VIP 专属歌曲同样校验权益
- **播放进度持久化**：播放中每 5 秒上报、暂停即存，切回同一首歌自动恢复上次进度（超过 10 秒且未接近结尾）
- **下载与离线有效期**：「我的音乐 → 我的下载」记录下载，VIP 离线有效期 30 天 / 普通用户 7 天，重复下载自动刷新，过期需重新下载；VIP 专属歌曲仅 VIP 可下载
- **收款账户绑定**：个人中心绑定支付宝 / 微信 / 银行卡（演示用途）收款账户，最多 5 个、账号脱敏展示、默认账户自动顺延
- **后台审计日志**：封禁 / 解封 / 申诉处理 / 公告发布自动留痕（操作人、对象、详情、IP），后台新增「审计日志」页面可按动作筛选
- **歌曲冻结与用户冻结记录（SRS ADM-02 / ADM-03）**：曲库后台每首歌曲可「冻结 / 解冻」——冻结需填原因（≤200 字），立即从曲库、搜索与播放中移除并写入审核流水（`FREEZE` / `UNFREEZE`），冻结期间不可编辑 / 发布，解冻后若仍为已发布状态会自动重新写回曲库；**创作者中心对被冻结作品显示冻结原因，并禁用编辑 / 提交审核 / 上下架 / 删除（后端同步拦截）**；用户后台封禁 / 解封都会写入 `t_user_ban_record` 并在用户列表「记录」弹窗中查看历史；**管理员账号不可被其他管理员封禁**，封禁原因要求 10~200 字
- **好友与私信**：互相关注即为好友，好友私信无限制；单向关注时只能发一条、等对方回复后才能再发。顶部「好友 / 关注 / 粉丝 / 未读私信」四个数字都可点击，直接切到对应列表；其中「关注」= 关注的人 + 关注的歌手（和名片、用户主页口径一致），「关注」列表分「歌手 / 用户」两组，歌手行可直接取消关注、点名称进歌手主页。支持按**用户 ID**（注册时自动生成的 8 位数字，如 `10000002`）精确搜索，或按用户名 / 昵称模糊搜索（搜自己也返回结果，标「自己」且不给关注 / 私信按钮），搜到即可直接关注、私信；个人中心与好友页展示「我的 ID」。私信会话独立成表（`t_social_session`），列表展示最后一条消息与未读数，支持**置顶**、**免打扰**；从歌曲评论区的用户主页点「私信」会带着 `?peer=<userId>` 跳到好友页并直接打开与该用户的会话
- **一起听歌房间**：填写房间名创建房间，系统分配 6 位房间号且**对房主长期固定**（换房间名、关闭后重新开房都用同一个号，好友可以长期记住）；可邀请互关好友（好友收到站内通知，点通知直接进房间）；好友进来时房间内所有人会看到「XXX 加入了房间」提示与房间动态；除房间号外还有**「正在进行的房间」列表**可直接加入；房主可改名、换歌、播放/暂停、**踢人、转让房主、调整人数上限（2~12）**，每 5 秒上报进度，成员按「上报进度 + 时间差」自动对齐。**进房后全局播放器就是房间播放器**：底部播放条显示「一起听 房间号 · 人数」，房主在首页/搜索/歌单随便点一首歌都会同步给房间，成员在任何页面都自动跟着听；房间里的人换歌由房主控制，成员点歌不会打乱房间；房间页还会同步显示**滚动歌词**（跟着房间进度高亮当前行）与**弹幕**（房间里所有人在线可见，60 字以内、2 秒一条防刷屏；**VIP 会员的弹幕是金色渐变字 + 金色描边 + 外发光 + VIP 标**，普通用户是白字细边）
- **退款与对账**：已支付的星币充值单支持**原路退款**（7 天内、星币未被消费）：先扣回星币，再调微信/支付宝退款接口，渠道失败会自动把星币退回；另有**定时对账**（每 5 分钟）把回调丢失的成功订单补记入账、超时未支付的订单关单，管理员也可手动触发
- **曲库浏览**：首页聚合（轮播、热门榜、新歌、流派、音乐人、新碟）、歌曲/歌手/专辑详情、播放量统计；顶栏「音乐人」进入独立的**音乐人列表页**（`/artists`，曲风筛选 + 分页 + 粉丝/作品数），首页「全部音乐人」也指向该页
- **猜你喜欢**：按最近 30 天收藏（权重 3）与播放（权重 1）计算流派偏好，召回同流派歌曲并按全站播放量排序，排除已收藏/已听歌曲；无行为时冷启动全站热门，推荐池缓存 Redis 1 小时，「换一批」在池内翻页
- **不感兴趣**：卡片角标一键反馈，卡片淡出移除、6 秒内可撤销；后端记录负反馈并立即失效推荐缓存，推荐时排除已点歌曲；同歌手 7 天内被点 2 次及以上会暂时屏蔽该歌手
- **卡片试听**：推荐卡片左下角「试听」按钮，独立 30 秒试听音频实例，与全局播放器互斥（互斥锁 currentPlayingId）；支持同一按钮暂停/继续、切歌互斥、试听到时/结束自动复位；切页、打开全屏播放器、点不感兴趣或换一批都会自动停止试听，试听行为同时计入播放记录
- **搜索**：中文 / 全拼 / 首字母检索，热门搜索词、搜索历史、单曲·歌手·专辑分类结果
- **沉浸播放**：底部迷你播放条、全屏黑胶唱片播放页、播放队列、上下曲、进度拖拽、音量、列表循环/单曲循环/随机、定时关闭
- **滚动歌词**：LRC 解析、逐句高亮、自动滚动、点击歌词跳转；歌词接口在 Redis 歌词缓存丢失时**自动回落 MySQL 并回填缓存**，避免重启/重建索引后歌词“消失”
- **收藏与歌单**：红心收藏、创建/编辑/删除歌单、添加/移除歌曲（二次确认）、歌单封面自动取首曲、最近播放
- **歌单收藏与歌单内排序**：歌单可被收藏/取消收藏（表 `pl_playlist_favorite`，「我的音乐」新增「收藏的歌单」页签、歌单详情显示收藏数）；歌单歌曲支持上移/下移调整顺序（`t_playlist_song.sort_order`，整单提交、一条 SQL 批量重排并校验歌曲集合，防止串歌单）；新增「发现歌单」页签展示社区公开歌单（`GET /api/library/playlists/public`，**自动排除自己的歌单**），歌单播放会累加 `play_count`（同一用户 5 分钟内重复播放只计一次）
- **曲库后台维护（SVC-02）**：歌曲/专辑/歌手/歌词/标签/曲风分类落 MySQL（`music_song`、`music_album`、`music_lyric`、`music_song_tag`、`music_category`、`cre_singer_info`），支持草稿新建/编辑、提交审核、审核通过（**通过即自动发布上线，无需再点发布**）/驳回、下架/重新发布，每次状态变化写 `music_song_audit` 审核记录；发布与下架自动同步 Redis 读模型（`fantasy:music:song:*` 等），因此首页/搜索/榜单无需改动即可生效；新增 `GET /api/music/songs/by-tag`、`GET /api/music/songs/by-category` 两个按标签、按曲风分类检索的接口。补充能力：**VIP 专属（`vip_only`）** 可在后台维护并随发布写入 `SongVO.vipOnly`；**一键重建索引**（`POST /api/music/admin/index/rebuild`）以 MySQL 为准恢复 Redis；专辑独立上下架（后台「专辑管理」页 `/admin/albums` 可增删改与上下架，**歌曲 / 专辑封面都从本机选图上传**，`kind=admin-cover` 落 `uploads/admin/cover/`）；曲风分类支持父子层级；`GET /api/music/admin/audits` 提供全局审核流水
- **歌手内容管理（SVC-02）**：后台新增「歌手内容」页（`/admin/singers`），维护歌手扩展资料——艺名、地区、曲风、简介、**头像 / 封面（本机选图上传，`kind=admin-avatar` / `admin-cover`）**、拼音首字母、启用状态，列表展示粉丝数 / 歌曲数 / 专辑数与状态；保存即 `syncArtist` 同步 Redis，前台「音乐人」页立刻生效；删除会先校验该歌手名下没有歌曲（有歌曲时提示先转移或删除），并清掉 Redis 里的歌手详情与索引。另修复网关把 `/api/music/**` 整段当公开接口、导致 `/api/music/admin/**` 拿不到登录身份（后台所有曲库操作一律 403）的问题
- **创作者中心（音乐人身份，SVC-02）**：**歌手就是平台用户**——普通用户在前台「创作者中心」（`/creator`）点「开通音乐人身份」，填艺名 / 地区 / 曲风 / 头像 / 主页封面后（**头像与封面都从本地选图上传**，走 `POST /api/user/uploads/image` 落到 `uploads/creator/{avatar|cover}/`，返回 URL 直接存入歌手资料，不再让用户手填图片地址），服务端在 `cre_singer_info` 建一条 `user_id = 当前用户` 的资料并把 `t_user.role` 升级为 `ARTIST`（以后台管理员身份不受影响），之后该账号同时拥有普通用户的全部能力与音乐人专属功能：数据看板（作品数 / 总播放 / 总收藏 / 已发布 / 待审核 + 播放排行 Top 10，并可切换**近 7 / 30 / 90 天播放趋势**——按天从播放记录聚合、Redis 按天累加当日播放数；**新增粉丝数、区间有效播放（≥30 秒）与有效播放率 / 完播率**）、维护自己的歌手资料（**简介不在开通时填写，之后在「编辑歌手资料」里随时补充**；保存即 `syncArtist` 同步 Redis，前台「音乐人」页立刻生效）、发布新歌（音频与封面都从本机上传：常见音频格式 MP3 / M4A / AAC / OGG / WAV / FLAC / WEBM 等 ≤ 100MB 走 `POST /api/user/uploads/audio`、封面走 `/api/user/uploads/image`，时长按音频元数据自动补齐（能否出声取决于浏览器/设备对该编码的支持）、**语种**（中文 / 英文 / 日文 / 韩文 / 其他，随作品保存并在歌曲详情返回）、**歌词支持导入本地 LRC 文件**（.lrc / .txt，≤2MB，读取后自动填入歌词框，可再手动修改或 AI 生成）；`POST /api/music/creator/songs` 强制把自己的 `artistId` 写成自己的歌手资料，避免伪造他人身份）、提交审核（草稿 → 自动 AI 审核：通过即发布上线，违规自动打回并通知原因，疑似转人工复核）、**每日创建上限 20 首**、查看 / 编辑 / **下架与重新上架** / **删除自己名下的作品**（`POST /api/music/creator/songs/{id}/offline|online`、`DELETE /api/music/creator/songs/{id}`，已发布的作品下架或删除会同步从曲库与检索中移除；越权操作返回「只能管理自己名下的歌曲」）。网关把 `/api/music/creator/**` 与 `/api/music/admin/**` 之外的音乐接口视为公开；角色升级失败只记日志、不影响创作者中心使用，收益结算（Settlement）尚未接入，看板中如实标注
- **移动端 App**：Capacitor + WebView 容器打包为**已签名 APK**，内置前端与音频资源；首启填写电脑局域网地址即可访问后端，换网络无需重装；启动页为固定尺寸居中的品牌标识，不随屏幕比例变形；VIP/论坛/本地音乐等新界面均完成手机端适配

---

## 二、技术栈

| 层次 | 技术选型 |
| --- | --- |
| 注册中心 / 配置中心 | **Nacos 2.5.4**（standalone，服务发现 + 配置管理） |
| 微服务框架 | **Spring Boot 3.2.12**、**Spring Cloud 2023.0.3**、**Spring Cloud Alibaba 2023.0.3.2** |
| 网关 | Spring Cloud Gateway（路由、全局 JWT 过滤器、CORS） |
| 服务调用 | OpenFeign + Spring Cloud LoadBalancer |
| 用户数据存储 | **MySQL 8.0**（`fantasy_mysql`，端口 3307）+ MyBatis-Plus 3.5.7 |
| 音乐数据存储 | **Redis**（`fantasy_redis`，端口 6380）：歌曲/歌手/专辑/歌词/榜单/流派索引 |
| 鉴权 | JWT（jjwt 0.12.6）+ Redis 登出黑名单 + BCrypt 密码加密 |
| 前端 | Vue 3.5 + Vite 6 + Pinia + Vue Router 4 + Axios |
| 移动端 | **Capacitor 8** + Android WebView 容器，Android SDK 36 / Gradle 8.14.3，JKS 自签名打包 |
| 前端视觉 | 原生 CSS 设计系统、Canvas 星空、CSS 动画/渐变、SVG 封面与头像生成 |
| 运行环境 | JDK 21、Maven 3.9、Node.js 24、Docker Desktop |

### 服务与端口

| 服务 | 端口 | 说明 |
| --- | --- | --- |
| fantasy-gateway | 8080 | 统一入口，路由 `/api/**` 与 `/uploads/**` |
| fantasy-user-service | 8081 | 用户、认证、资料（MySQL） |
| fantasy-music-service | 8082 | 曲库、推荐、搜索、歌词（Redis） |
| fantasy-library-service | 8083 | 收藏、歌单、播放记录（MySQL） |
| fantasy-ai-service | 8084 | AI 内容安全语义复核、歌曲音频审核（敏感词 + 语音识别 + 大模型）、歌词生成 |
| fantasy-redis | 6380 | Redis 容器 |
| fantasy-mysql | 3307 | MySQL 容器 |
| fantasy-nacos | 8848 / 9848 | Nacos 容器 |
| 前端 dev server | 5173 | Vite |

### 系统架构

```text
                    ┌──────────────────────────────┐
  浏览器 (Vue3) ───▶ │  fantasy-gateway :8080        │
                    │  ├─ 路由转发 (lb://)          │
                    │  ├─ JWT 校验 + 透传用户头      │
                    │  └─ CORS                      │
                    └───────┬───────────┬───────────┘
                            │           │
             ┌──────────────┘           └───────────────┐
             ▼                                          ▼
  ┌────────────────────┐   Feign    ┌────────────────────┐
  │ fantasy-user :8081 │            │ fantasy-music :8082│
  │ 用户/认证 (MySQL)  │            │ 曲库 (Redis)       │
  └────────────────────┘            └─────────▲──────────┘
             ▲                                 │ OpenFeign
             │                    ┌────────────┴───────────┐
             │                    │ fantasy-library :8083  │
             │                    │ 收藏/歌单 (MySQL)      │
             │                    └────────────────────────┘
             └──────────── Nacos 2.5.4（注册 + 配置）────────────┘
```

---

## 三、快速开始

### 0. 前置条件

- JDK 21、Maven 3.9+、Node.js 18+、Docker Desktop
- 本地 3307 / 6380 / 8848 / 8080-8083 / 5173 端口空闲

> 机器上没有全局 JDK 21 / Maven 时，可以把它们直接解压到项目根的 `.tools/`（已 gitignore，不随仓库推送）：
> `.tools\jdk*\bin\java.exe` 与 `.tools\apache-maven-*\bin\mvn.cmd` 会被 `scripts\start-backend.ps1` 自动识别，
> 不需要改系统 `JAVA_HOME` / `PATH`。脚本的挑选顺序是：`.tools` → `JAVA_HOME`/`PATH` → `~\.jdks` → `~\.m2\wrapper\dists` 里的 Maven。

> **密钥不再有默认值**：`fantasy.jwt.secret`（JWT 签名）与 `fantasy.internal.key`（网关给 `X-User-*` 身份头签名）
> 必须由环境变量 `FANTASY_JWT_SECRET` / `FANTASY_INTERNAL_KEY` 注入；缺失、过短或仍是随仓库公开的历史示例值时**启动直接失败**。
> 本地不用手动设置：`scripts\start-dev.ps1` 首次运行会生成随机值并持久化到 `.tools\dev-jwt-secret.txt` /
> `.tools\dev-internal-key.txt`（均已 gitignore），四个服务共用同一组；在 IDEA 里直接 Run 也会自动生成同一组文件
> （见下面「在 IntelliJ IDEA 里直接 Run」）；服务器部署见 `deploy/README.md`。

### 1. 启动基础设施

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-infra.ps1
```

会确保三个容器存在并启动：

- `fantasy-redis`（6380→6379，开启 AOF）
- `fantasy-mysql`（3307→3306，root 密码 `Fantasy@2026`，数据库 `fantasy_music`）
- `fantasy-nacos`（8848/9848，standalone，关闭鉴权）

> `my-redis` 是用户自用实例，本项目不占用；如需把旧数据迁移到新实例，可执行 `python scripts/migrate_redis.py --delete-source`。

**日常启动只需要保证 Docker 在跑**：

- 本项目用的是**容器**里的 Redis（`fantasy-redis`，宿主机 6380）和 MySQL（`fantasy-mysql`，宿主机 3307），
  **不是** Windows 原生 Redis 服务（那个监听 6379，属于 `my-redis`/自用实例，本项目不连它）；
- 两个容器都已设置 `--restart unless-stopped`，Docker Desktop 也开了开机自启，
  所以开机后等 Docker Desktop 起来（托盘图标无进度条），容器会自己恢复，**一般不需要手动 `docker start`**；
- 如果 `docker ps` 里看不到它们（比如手动 `docker stop` 过、或 Docker 重启时被中断），
  执行 `docker start fantasy-mysql fantasy-redis`，或直接用下面的一键脚本，它内部就会做这件事；
- 想在 IDEA 里点「Run」跑服务时，**先确认这两个容器是 Up**，否则会报
  `Communications link failure` / `Unable to connect to Redis`。

### 2. 发布 Nacos 配置

```powershell
powershell -ExecutionPolicy Bypass -File scripts\init-nacos-config.ps1
```

发布 `fantasy-common.yaml`、`fantasy-gateway.yaml`、`fantasy-user-service.yaml`、
`fantasy-music-service.yaml`、`fantasy-library-service.yaml` 五个配置。

### 3. 启动后端

```powershell
cd backend
mvn -DskipTests package            # 首次需要编译打包
cd ..
powershell -ExecutionPolicy Bypass -File scripts\start-backend.ps1
```

脚本会依次启动 user → music → library → gateway，并轮询 `/actuator/health` 等待就绪。
停止服务：`scripts\stop-backend.ps1`。

开发时如果不想跑 Nacos（省内存、启动更快），用 **dev-lite**：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\start-dev.ps1
# 只启动需要改的服务
powershell -ExecutionPolicy Bypass -File scripts\start-dev.ps1 -Services user,library
```

dev-lite 只启动 MySQL / Redis 容器，后端以 `dev` profile 运行：关闭 Nacos 注册与配置，Feign 与网关改用本地静态服务发现（见各服务的 `application-dev.yml`），JVM 堆也调小到 384MB。
需要验证 Nacos 配置中心或服务注册时，仍然使用 `start-infra.ps1` + `start-backend.ps1`（可选 `-Services user,music` 按需启动）。

首次启动时，`fantasy-music-service` 会把 `classpath:data/catalog.json` 中的曲库写入 Redis（69 首歌曲、19 位音乐人、21 张专辑）。
修改曲库后重新导入：`scripts\reseed-catalog.ps1`。

#### 在 IntelliJ IDEA 里直接 Run

四个服务都可以直接在 IDEA 里点「Run」（或 Debug），**不需要手动配环境变量、也不需要额外参数**：

- 直接运行 `UserServiceApplication` / `MusicServiceApplication` / `LibraryServiceApplication` / `GatewayApplication`；
- 各服务 `application.yml` 里写了 `spring.profiles.default: dev`：没有显式指定 profile 时自动落在 dev，
  即关闭 Nacos、业务服务只监听 `127.0.0.1`、网关使用本地静态服务发现（网关仍监听对外地址，手机可访问）；
- 密钥由 `DevSecretBootstrap`（在 `fantasy-common`，通过 `META-INF/spring.factories` 注册）自动补齐：
  首次启动会发现没配 `FANTASY_JWT_SECRET` / `FANTASY_INTERNAL_KEY`，在源码根生成
  `.tools\dev-jwt-secret.txt` / `.tools\dev-internal-key.txt` 并注入，四个服务共用同一组
  （与 `scripts\start-dev.ps1` 共用同样的文件，所以命令行启动和 IDE 启动签出的登录态互相通用）；
- 自动注入只对「本地源码工程」生效：向上能找到 `backend/pom.xml` 才启用，`prod` profile 一律跳过，
  服务器上的 jar（`/opt/fantasy`）仍然严格失败；想关掉用 `-Dfantasy.dev-secrets.enabled=false`；
- 已经配过值（环境变量 / VM options / yml）时不会被覆盖；配了但不可用（过短、仍是历史示例值）依旧启动失败；
- 启动前先让 MySQL `3307` / Redis `6380` 在跑：`docker start fantasy-mysql fantasy-redis`
  （或 `scripts\start-infra.ps1`；**这是最常见的报错原因**）。

仓库还带 4 个共享运行配置（`.run/` 目录，右上角下拉框可见）：`user-service (dev)` /
`music-service (dev)` / `library-service (dev)` / `gateway (dev)`，显式带 `--spring.profiles.active=dev`
与「关闭 Nacos」参数，行为与裸 Run 一致，适合想固定参数时使用。

启动顺序建议 `user → music → library → gateway`；如果脚本起过的服务还在跑，IDEA 会报
`Port 8080~8083 was already in use`，先执行 `scripts\stop-backend.ps1`。

### 4. 启动前端

```powershell
cd frontend
npm install
npm run dev
```

浏览器访问 <http://127.0.0.1:5173>。

开发服务器会监听 `0.0.0.0`，启动时在 `Local` 下方额外打印一行局域网地址，手机与电脑连同一 Wi-Fi 后可直接打开：

```text
  ➜  Local:   http://localhost:5173/
  ➜  Network: http://192.168.1.23:5173/
  ➜  手机访问:  http://192.168.1.23:5173/   (WLAN)
```

网页版的 `/api`、`/uploads` 由 Vite 代理到网关 8080，手机浏览器无需再填服务器地址。
若手机连不上：当前 Wi-Fi 为「公共网络」时 Node 通常已有放行规则；否则以管理员身份运行
`scripts\open-firewall.ps1` 放行 TCP 5173 与 8080（或把网络类型改为「专用网络」），并确认路由器未开启 AP 隔离。

**演示账号：`fantasy` / `fantasy123`**（也可自行注册）。另有本地演示账号：`vip_member`（2 天普通 VIP）、`svip_member`（365 天超级 SVIP，用于验证分级曲库/挂件/套餐）、`internal_test`（内测角色，个人主页最下方可免费续费 / 模拟 VIP 过期）、`artist_demo`（歌手账号，已开通音乐人身份，可直接进创作者中心发布 / 管理作品）；登录页下方也给出了演示 / 歌手 / 管理员账号的提示。
短信验证码登录可使用本地测试号码 `13800000000` / `13800000001`（验证码直接回显，不真正发短信）；邮箱验证码登录可使用本地测试邮箱 `test@fantasy.fm` / `test2@fantasy.fm`（验证码直接回显，不真正发邮件）。

> 换绑手机号 / 邮箱的验证码在演示环境通过 `fantasy.security.expose-code: true` 回显；登录 / 注册短信走 Spug 推送助手短信 Webhook（`fantasy.sms.url`），邮箱验证码走邮件 Webhook（`fantasy.mail.url`），其他手机号 / 邮箱会真实下发，验证码 5 分钟内有效。

### 5. 验证

```powershell
python scripts\smoke_test.py                   # 后端接口冒烟测试（28 项）
python scripts\smoke_test_vip_comment.py       # VIP/支付/歌曲论坛接口冒烟测试（30 项）
python scripts\smoke_test_svip.py              # 普通 VIP / 超级 SVIP 分级（21 项）
python scripts\smoke_test_wallet_hardening.py  # 钱包安全边界（充值方式必填 / 金额边界 / 提现渠道，10 项）
python scripts\smoke_test_song_purchase.py     # 四档收听级别 + 收费单曲购买（27 项，含并发重复扣费回归）
python scripts\verify_nacos_config.py          # Nacos 配置/注册校验
cd frontend; node scripts\e2e_new_features.mjs # 新功能端到端验收（Playwright，桌面 + 手机，50 项断言）
```

### 5.1 数据库初始化 / 重置

- MySQL 建库脚本：`database/mysql-schema.sql`（12 张表的结构）；Redis 没有 schema，曲库索引由 music-service 从 `catalog.json` 自动重建。
- 一键脚本：

```powershell
scripts\reset-db.ps1 -Mode Full    # 清空 MySQL + Redis 并恢复演示数据（需输入 YES 确认）
scripts\reset-db.ps1 -Mode Vip     # VIP 过期时只刷新 vip_member / svip_member / internal_test，不清空数据
scripts\reset-db.ps1 -Mode Redis   # 只清空 Redis 并重新导入曲库索引
scripts\export-db.ps1              # 重置前备份 MySQL（结构 + 数据）
scripts\apply-migrations.ps1       # 结构升级：执行 database/migrations 里尚未执行的迁移（幂等，可重复跑）
```

> 拉取到别人新增的字段/表后，先跑一次 `scripts\apply-migrations.ps1` 再启动服务；
> `spring.sql.init` 的 `CREATE TABLE IF NOT EXISTS` 不会给已有表补列，否则会报
> `Unknown column 'xxx' in 'field list'`。

详细说明、Docker 数据卷注意事项和还原命令见 `database/README.md`。

### 6. 安装手机 App（可选）

APK 生成在 `mobile/dist/幻乐-FantasyMusic-v1.0.0.apk`（自签名，包名 `com.fantasy.music`）。
安装包不纳入版本库，修改代码后双击 `frontend/android/一键打包APK.bat` 即可重新生成。

```text
① 手机与电脑连同一 Wi-Fi（推荐电脑连手机热点，避免校园网 AP 隔离）
② 电脑执行 scripts\lan-info.ps1 获取 IPv4 地址
③ 首次使用以管理员身份执行 scripts\open-firewall.ps1 放行 8080
④ 把 APK 传到手机安装 → 打开 App → 填写 http://<电脑IP>:8080 → 测试连接 → 保存
⑤ 登录 fantasy / fantasy123
```

原理：APK 内置全套前端与音频，只有接口请求走局域网到电脑的网关，因此换 IP 只需在 App 内改地址。
详细步骤与常见问题见本机 `docs/移动端安装与局域网访问说明.md`（该目录仅保留在本地，不随仓库推送）。

重新打包（修改前端后）：

```powershell
cd frontend
npm run mobile:apk
```

或者直接双击 **`frontend/android/一键打包APK.bat`**：脚本会自动检测 JDK 21 与 Android SDK，依次完成「前端构建 → cap sync → Gradle 签名打包 → 复制到 mobile/dist」，无需打开 IDEA。
只想重新编译原生代码时可运行 `build-apk.ps1 -SkipWeb`（前提是之前已经 `cap sync` 过，否则会提示先完整跑一次）。

> **在 Android Studio / IDEA 里直接打开 `frontend/android` 工程前**，必须先执行一次：
> ```powershell
> cd frontend
> npm run mobile:sync      # = vite build + cap sync android
> ```
> 因为 `android/app/capacitor.build.gradle` 会 apply `capacitor-cordova-android-plugins/cordova.variables.gradle`，
> 而这个目录是 `cap sync` 生成的（被 `frontend/android/.gitignore` 忽略，不在仓库里）。
> 没有先 sync 就点 Gradle Sync，会报
> `Could not read script '.../capacitor-cordova-android-plugins/cordova.variables.gradle' as it does not exist`。

首次同步 Android 工程还需要两样东西（国内网络最容易卡在这里）：

| 依赖 | 现状 / 处理 |
| --- | --- |
| Gradle 发行版 8.14.3（约 130MB） | `gradle/wrapper/gradle-wrapper.properties` 已改用**腾讯云镜像**（`services.gradle.org` 在国内常报 `Connect timed out`），超时从 10s 调到 60s；依赖仓库同样走阿里云镜像（见根 `build.gradle`） |
| Android SDK（compileSdk 36 / build-tools 36.0.0 / minSdk 24） | 默认路径 `%LOCALAPPDATA%\Android\Sdk`。**没装的话** Gradle 会报 `SDK location not found. Define a valid SDK location with an ANDROID_HOME ... or by setting the sdk.dir path in local.properties`。用 Android Studio 的 SDK Manager 装，或 `sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0"`，之后在 `frontend/android/local.properties`（已 gitignore）写 `sdk.dir=...` |

### 7. 部署到服务器

一键部署脚本与预编译部署包见 **`deploy/README.md`**（含 Docker 与 Ubuntu 原生两套方案、
国内服务器拉不到 Docker 镜像时的替代做法、备份与故障排查）。

### 8. 代码更新后如何同步到服务器

改完代码不用重新部署整套，三种方式任选：

**日常更新三步（照这个顺序，最容易踩的坑在第一和第二步之间）**

```powershell
# ① 先停掉本机正在跑的后端 —— 否则它锁住 backend\target\*.jar，
#    Maven 的 repackage 会报 "Unable to rename 'xxx.jar' to 'xxx.jar.original'"
powershell -ExecutionPolicy Bypass -File scripts\stop-backend.ps1

# ② 提交（工作区不干净脚本会拒绝发版）
git add -A; git commit -m "feat(xxx): ..."

# ③ 发版（脚本自带服务占用检测，第一步忘了会直接提示）
powershell -ExecutionPolicy Bypass -File scripts\push-update.ps1 -Server 101.37.173.194 -Key .tools\local\ssh\_fantasy-deploy.pem

# 之后想继续在本机调试再拉起来
powershell -ExecutionPolicy Bypass -File scripts\start-dev.ps1
```

**按改动类型选参数**

```powershell
# 前后端都改（默认）
powershell -ExecutionPolicy Bypass -File scripts\push-update.ps1 -Server <服务器IP> -Key <密钥.pem>
# 只改前端（快，1-2 分钟）
scripts\push-update.ps1 -Server <IP> -Key <pem> -SkipBuild
# 只改后端（不构建上传前端）
scripts\push-update.ps1 -Server <IP> -Key <pem> -NoWeb
```

脚本会：编译 → 打包 → 上传 → **逐个比对 sha256** → **只覆盖变化的文件** →
**只重启受影响的服务** → 轮询接口到 200。只改前端时后端一个进程都不重启。

**发版前的 Git 检查（防止把半成品推上生产）**

- 工作区有未提交改动 → **直接拒绝**，并列出改动文件；确认无误可加 `-AllowDirty` 强制发版
- 当前分支落后上游 → **直接拒绝**，要求先 `git pull`，避免用旧代码覆盖别人的修复
- 当前分支领先上游 → 只提示（这些提交还没推送到远端）
- 跳过全部检查：`-SkipGitCheck`

发版成功后会把版本信息写入服务器 `/opt/fantasy/VERSION`：

```
commit=937d51b
branch=master
dirty=False
deployed_at=2026-10-30 12:50:37
deployed_by=26049
```

**② 开发期自动同步（watch 模式）**

```powershell
# 只监听前端：保存后 4-7 秒线上生效
powershell -ExecutionPolicy Bypass -File scripts\watch-update.ps1 -Server <IP> -Key <pem>
# 同时监听后端：只重启改动的那一个服务，20-40 秒生效
scripts\watch-update.ps1 -Server <IP> -Key <pem> -WithBackend
```

> 想真正零延迟的热更新只有本机开发时才有（`npm run dev` 的 HMR）；
> 服务器跑的是生产构建产物，后端 Java 最小生效粒度就是重启进程。

**两类改动脚本不会替你处理：**

- **表结构**：服务只执行 `CREATE TABLE IF NOT EXISTS`，给已有表加字段必须手动
  `ALTER TABLE`，同时同步 `db/schema.sql` 与 `database/mysql-schema.sql`；
- **配置 / Nginx**：改 `/opt/fantasy/fantasy.env`、`application-prod.yml` 或站点配置后，
  需要手动 `systemctl restart` 或 `nginx -t && systemctl reload nginx`。

**发版后怎么确认成功**

| 检查 | 做法 |
| --- | --- |
| 站点 | 打开 `http://101.37.173.194/`（应 200） |
| 接口 | `curl http://101.37.173.194/api/meta/config`，返回 `code=200` |
| 版本 | `ssh root@101.37.173.194 'cat /opt/fantasy/VERSION'`，`commit` 应等于本地 `git rev-parse --short HEAD` |
| 服务 | `ssh root@101.37.173.194 'systemctl is-active fantasy@{user,music,library,gateway} nginx'` 全 `active` |

> 改动了 `frontend/.env.mobile`（APK 内置服务器地址）不会随 `push-update` 生效，
> 需要 `cd frontend; npm run mobile:apk` 重新出安装包。



---

## 四、目录结构

```text
MusicPlatform/
├─ backend/
│  ├─ fantasy-common/          # 统一响应、错误码、JWT 工具、模型
│  ├─ fantasy-common-web/      # 用户上下文过滤器、全局异常处理
│  ├─ fantasy-gateway/         # Spring Cloud Gateway + JWT 鉴权
│  ├─ fantasy-user-service/    # 用户与认证服务（MySQL）
│  ├─ fantasy-music-service/   # 曲库服务（Redis）+ 种子数据
│  └─ fantasy-library-service/ # 收藏/歌单服务（MySQL）+ OpenFeign
├─ frontend/
│  ├─ public/                  # 封面、头像 SVG，试听音频
│  ├─ src/                     # Vue3 应用（views / components / stores / api）
│  ├─ android/                 # Capacitor Android 工程（签名配置、图标、启动屏）
│  └─ scripts/                 # 截图巡检、端到端校验等开发脚本
├─ mobile/
│  ├─ dist/                    # 已签名 APK 发布目录
│  └─ resources/               # 图标 / 启动屏源图
├─ assets/screenshots/         # README 中展示的界面截图
├─ scripts/                    # 基础设施、构建、数据、测试脚本
└─ README.md
```

---

## 五、数据设计

### MySQL（用户与关系数据）

- `t_user`：用户名/密码（BCrypt）/昵称/头像/签名/性别/生日/邮箱/手机号/角色/状态/警告次数/VIP 字段/装扮字段/时间戳，其中 `user_no` 是对外用户 ID（注册时自动生成的 8 位数字，唯一索引 `uk_user_no`，用于按 ID 搜人）
- `t_user_settings`：消息通知偏好开关（评论/点赞/关注/私信/系统，默认全部开启）
- `t_vip_order`：VIP 订单（订单号/套餐/等级 tier=VIP·SVIP/天数/价格/状态 PENDING·PAID/模拟支付方式/支付时间）
- `t_favorite`：用户收藏（唯一索引 user_id + song_id）
- `t_playlist`：歌单（名称/简介/封面/公开状态/歌曲数/播放数）
- `t_playlist_song`：歌单歌曲关联（级联删除，`ON DELETE CASCADE`）
- `t_play_history`：行为流水（播放 / 收藏，含 `is_completed`、`play_duration`），驱动「猜你喜欢」流派偏好与后续听歌统计
- `t_user_dislike`：负反馈表（`user_id + song_id` 唯一，提交时快照 `artist_id`），驱动推荐排除与同歌手降权
- `t_comment`：歌曲论坛评论（根评论 `root_id=null` + 楼中楼回复，`like_count` 点赞数）
- `t_comment_like`：评论点赞（`comment_id + user_id` 唯一，幂等切换）
- `t_user_follow`：关注关系（`user_id + target_id` 唯一），互相关注即好友
- `t_social_message`：私信（`from_id` / `to_id` / 内容 / 已读标记），非好友「一条等到回复」规则据此判定
- `t_social_session`：私信会话（`user_id + peer_id` 唯一，最后一条消息摘要 / 未读数 / 置顶 / 免打扰），发消息时双向维护
- `t_pay_refund`：充值退款单（退款单号 / 原订单号 / 渠道 / 金额 / 扣回星币 / 状态 / 渠道退款单号 / 是否管理员代退）
- `t_listen_room`：一起听歌房间（6 位房间号，房主固定不变 / 房主 / 房间名 / 当前歌曲 / 播放状态 / 上报进度与时间点 / 人数上限）
- `t_listen_room_member`：房间成员（`room_id + user_id` 唯一，`last_active_time` 作心跳，超 5 分钟视为离开）
- `t_listen_room_event`：房间事件（JOIN / LEAVE / SONG / INVITE / CLOSE / KICK / TRANSFER），房间页轮询后弹「XXX 加入了房间」等提示

表结构由各服务的 `src/main/resources/db/schema.sql` 在启动时自动创建（`CREATE TABLE IF NOT EXISTS`）。

### Redis（音乐信息）

| Key 模式 | 类型 | 用途 |
| --- | --- | --- |
| `fantasy:music:song:{id}` | String(JSON) | 歌曲详情 |
| `fantasy:music:artist:{id}` / `album:{id}` | String(JSON) | 歌手 / 专辑 |
| `fantasy:music:lyric:{id}` | String | LRC 歌词 |
| `fantasy:music:songs` / `artists` / `albums` | Set | 全量索引 |
| `fantasy:music:genre:{流派}` | Set | 流派索引 |
| `fantasy:music:rank:play` | ZSet | 播放量排行（同时承载播放量自增） |
| `fantasy:music:play:dedup:{userId}:{songId}` | String | 播放去重标记（5 分钟，SRS BR-15） |
| `fantasy:music:play:rate:{userId}` | String | 用户每分钟播放上报计数（风控） |
| `fantasy:music:risk:users` | ZSet | 异常频次用户集合（score=触发时间戳） |
| `fantasy:music:rank:new` | ZSet | 新歌排行（按发行日） |
| `fantasy:music:home:banners` | List | 首页轮播 |
| `fantasy:music:hot:keywords` | ZSet | 热门搜索词 |
| `fantasy:auth:blacklist:{jti}` | String(TTL) | 登出后的 JWT 黑名单 |
| `fantasy:user:banned` | ZSet | 封禁用户（member=userId，score=解封时间戳秒；永久封禁=远期哨兵值），网关按 score 判断，到期自动放行 |
| `fantasy:user:ban:info:{userId}` | Hash(TTL) | 封禁详情（原因 / 天数 / 起止时间），供封禁提示页展示 |
| `fantasy:library:recommend:guess:{userId}` | String(JSON, TTL 1h) | 「猜你喜欢」推荐池（流派召回结果） |
| `fantasy:user:verify:code:{channel}:{target}` | String(TTL 5min) | 换绑手机号 / 邮箱验证码 |
| `fantasy:auth:sms:code:{phone}` | String(TTL 5min) | 短信登录 / 注册验证码 |
| `fantasy:auth:sms:cooldown:{phone}` | String(TTL 60s) | 短信重发冷却 |
| `fantasy:auth:sms:attempts:{phone}` | String(TTL 5min) | 短信验证码错误次数 |
| `fantasy:auth:email:code:{email}` | String(TTL 5min) | 邮箱登录 / 注册验证码 |
| `fantasy:auth:email:cooldown:{email}` | String(TTL 60s) | 邮箱验证码重发冷却 |
| `fantasy:auth:email:attempts:{email}` | String(TTL 5min) | 邮箱验证码错误次数 |

---

## 六、关于音频与图片

- **原创曲库**：69 首虚构歌曲 / 21 张专辑 / 19 位音乐人，歌词为本项目原创撰写，不含任何版权内容（`frontend/public/audio/team/` 下的团队共享测试曲除外，见下）。
- **试听音频**：`scripts/generate_audio.py` 用 numpy + ffmpeg 程序化合成的 8 段 100 秒氛围音乐（无外部素材）。
- **本地珍藏**：经项目所有者授权，从本机 `G:\Music&Video` 复制 5 首真实 MP3（`frontend/public/audio/local-*.mp3`）用于完整播放演示，仅作本地课程演示用途，请勿二次分发。
- **团队共享测试音乐**：`frontend/public/audio/team/` 中的测试音频随 Git 分发（不依赖 `uploads/`）。拉取后执行 `python scripts\seed_shared_music.py` 会把共享曲按歌名幂等导入曲库并发布；已存在同名歌曲会跳过，不修改任何已有数据。该目录中的真实歌曲仅用于本地课程演示，请勿二次分发。
- **封面 / 头像**：`scripts/generate_covers.py`、`scripts/generate_avatars.py` 生成的纯 SVG 几何星空图，无版权风险。

## 七、已知限制 / 后续计划

- 头像与图片目前保存在本地 `uploads/` 目录（等价于对象存储的本地实现），后续可替换为华为云 OBS。
- 猜你喜欢的召回目前基于「流派」这一层标签，尚未引入协同过滤、向量召回与实时行为流；负反馈目前支持按歌曲排除与按歌手临时屏蔽。
- 卡片试听固定 30 秒，暂未提供手动拖动进度；试听计入播放记录后，该歌曲也会按「已听过」从推荐池排除。
- 装扮、听歌统计等功能尚未实现，将按需求规划分批推进（歌曲论坛评论、站内消息通知、好友与私信、一起听歌房间、封禁申诉与运营后台已完成）。
- 定时任务与 WebSocket 实时能力尚未接入：站内通知当前由 header 每 30 秒轮询拉取，VIP 到期提醒以客户端全局弹窗实现。
- 支付为课程演示的模拟通道：点击「完成支付」即视为支付成功，不接入真实支付接口、不产生扣费。

---

## 八、开发辅助脚本

| 脚本 | 用途 |
| --- | --- |
| `scripts/start-infra.ps1` | 启动 Redis / MySQL / Nacos 容器 |
| `scripts/init-nacos-config.ps1` | 发布 Nacos 配置 |
| `scripts/start-backend.ps1` / `stop-backend.ps1` | 启停四个微服务（含健康检查） |
| `scripts/reseed-catalog.ps1` | 重新导入曲库到 Redis |
| `scripts/smoke_test.py` | 28 项接口冒烟测试 |
| `scripts/smoke_test_vip_comment.py` | VIP / 模拟支付 / 歌曲论坛接口冒烟测试（30 项） |
| `scripts/smoke_test_svip.py` | 普通 VIP / 超级 SVIP 分级：曲目试听、下载、降级拦截、升级折算（21 项） |
| `scripts/smoke_test_wallet_hardening.py` | 钱包安全边界：充值方式必填、金额上下限、提现渠道（10 项） |
| `scripts/seed_vip_accounts.py` | 创建 VIP / SVIP / 内测 / 歌手演示账号，把 `fantasy` 复位为普通账号，并写入论坛演示乐评 |
| `scripts/seed_demo_data.py` | 生成演示账号与歌单数据 |
| `scripts/seed_shared_music.py` | 把 `frontend/public/audio/team/` 的团队共享测试曲幂等导入曲库并发布 |
| `scripts/generate_catalog.py` | 生成曲库种子 JSON |
| `scripts/generate_covers.py` / `generate_avatars.py` / `generate_audio.py` | 生成封面、头像、试听音频 |
| `scripts/update_excel_vip_forum_import.py` | 同步本轮功能到需求 Excel（已解决 + 整行标红 + 补录 Story/Task） |
| `scripts/package-deploy-kit.ps1` | 本机打包「预编译部署包」（jar + dist + 部署文件，约 219MB） |
| `scripts/push-update.ps1` | 改完代码一条命令增量同步到服务器（只覆盖变化文件、只重启受影响服务） |
| `scripts/watch-update.ps1` | 开发期 watch 模式：保存即自动构建并同步（前端 4-7 秒线上生效） |
| `frontend/scripts/ui_screenshot.mjs` | Playwright 截图巡检（需 `npm i --no-save playwright-core`） |
| `frontend/scripts/e2e_new_features.mjs` | Playwright 新功能端到端验收（桌面 + 手机，含截图） |

### 9. 支付通道（星币充值）

星币充值支持三种支付方式，前端在「个人中心 → 星币钱包」里切换：

| 方式 | 走什么 | 前置条件 | 行为 |
| --- | --- | --- | --- |
| `MOCK` | 后端直接置为已支付 | 仅 dev（prod 强制关闭） | 演示默认，不产生真实扣费 |
| `ALIPAY` | 支付宝**沙箱**电脑网站支付（`alipay.trade.page.pay`）+ 当面付预下单 | 沙箱 APPID + 应用私钥 + 支付宝公钥 | 返回二维码/收银台链接，付完由异步回调入账 |
| `WXPAY` | 微信支付 **APIv3 Native 扫码**（`/v3/pay/transactions/native`） | 商户号 + 商户 API 证书序列号 + `apiclient_key.pem` + APIv3 密钥 | 前端把 `code_url` 画成二维码，微信扫码付款；异步回调入账，**没有公网回调时靠前端轮询 `/api/user/wallet/recharge/{id}/status` 主动查单补单** |

VIP 会员按之前的约定**只能用星币购买**，支付宝/微信只负责买星币。

> **微信支付固定金额（演示模式）**：微信渠道下单时统一按 `FANTASY_PAY_WXPAY_PAY_AMOUNT_YUAN`（默认 **0.01** 元，即 1 分，微信 Native 允许的最小金额）收款，充多少星币都只付 1 分钱；订单金额、星币到账、退款对账仍按套餐走（订单里记的是套餐价，退款按实际收款 0.01 元退）。回调金额校验收敛为「订单金额 或 微信实收金额」二者之一，避免压价后被判金额不匹配而不入账。**生产环境请把该变量设为 0 关闭**（0 表示按订单金额收款）。

配置全部走环境变量（仓库里没有任何密钥），服务器写在 `/opt/fantasy/fantasy.env`（600 权限）：

```ini
FANTASY_PAY_ALIPAY_ENABLED=true
FANTASY_PAY_ALIPAY_APP_ID=9021xxxxxxxxxxxx
FANTASY_PAY_ALIPAY_PRIVATE_KEY=<应用私钥 PKCS#8 base64 单行，去 PEM 头尾>
FANTASY_PAY_ALIPAY_PUBLIC_KEY=<支付宝公钥 base64 单行>
FANTASY_PAY_ALIPAY_GATEWAY=https://openapi-sandbox.dl.alipaydev.com/gateway.do
FANTASY_PAY_ALIPAY_NOTIFY_URL=http://<公网地址>/api/user/pay/alipay/notify
FANTASY_PAY_ALIPAY_RETURN_URL=http://<公网地址>/vip

FANTASY_PAY_WXPAY_ENABLED=true
FANTASY_PAY_WXPAY_APP_ID=wx74862e0dfcf69954
FANTASY_PAY_WXPAY_MCH_ID=1558950191
FANTASY_PAY_WXPAY_SERIAL_NO=<商户 API 证书序列号>
FANTASY_PAY_WXPAY_API_V3_KEY=<32 位 APIv3 密钥>
FANTASY_PAY_WXPAY_PRIVATE_KEY=<apiclient_key.pem 内容：单行 base64 或 PEM 全文均可>
FANTASY_PAY_WXPAY_GATEWAY=https://api.mch.weixin.qq.com
FANTASY_PAY_WXPAY_NOTIFY_URL=http://<公网地址>/api/user/pay/wechat/notify
# 微信侧统一扣款金额（元），默认 0.01（1 分，微信允许的最小金额）；设为 0 即按订单金额正常收款（生产必须 0）
FANTASY_PAY_WXPAY_PAY_AMOUNT_YUAN=0.01
```

要点：

- 回调地址 `/api/user/pay/alipay/notify`、`/api/user/pay/wechat/notify` 都在网关白名单里（支付平台服务器没有登录态）：
  支付宝靠 **RSA2 验签 + app_id 校验**，微信靠 **平台证书验签（`Wechatpay-Serial` → `/v3/certificates` 解密并缓存）+ mchid/appid 校验 + APIv3 密钥 AES-256-GCM 解密**；
- 回调处理是**幂等**的：重复通知只生效一次；金额与订单不一致会拒绝并留日志；
- 微信 APIv3 的两个易错点已在代码里处理：请求必须带 `Content-Type: application/json`（否则 `INVALID_REQUEST`）、查询/下单需 `Accept-Language: zh-CN`（否则 `406 PARAM_ERROR`）；
- 私钥、`apiclient_key.pem`、APIv3 密钥**绝不进仓库**（`.tools/` 与 `deploy/.env` 都已 gitignore）；
- 本地没有公网地址时，微信回调到不了，**充值页轮询会主动查单补单**，付完钱照样立即到账；
- 支付宝沙箱的「应用公钥」要上传到沙箱控制台，`FANTASY_PAY_ALIPAY_PUBLIC_KEY` 必须填控制台里的**支付宝公钥**（不是应用公钥）。

