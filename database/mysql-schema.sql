-- MySQL dump 10.13  Distrib 8.4.13, for Linux (x86_64)
--
-- Host: localhost    Database: fantasy_music
-- ------------------------------------------------------
-- Server version	8.4.13

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Current Database: `fantasy_music`
--

CREATE DATABASE /*!32312 IF NOT EXISTS*/ `fantasy_music` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci */ /*!80016 DEFAULT ENCRYPTION='N' */;

USE `fantasy_music`;

--
-- Table structure for table `cre_singer_follow`
--

DROP TABLE IF EXISTS `cre_singer_follow`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `cre_singer_follow` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '关注人（t_user.id）',
  `singer_id` bigint unsigned NOT NULL COMMENT '被关注歌手（cre_singer_info.id）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_singer` (`user_id`,`singer_id`),
  KEY `idx_singer_time` (`singer_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='歌手关注关系';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `cre_singer_info`
--

DROP TABLE IF EXISTS `cre_singer_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `cre_singer_info` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned DEFAULT NULL COMMENT '?????ID??????????????????',
  `name` varchar(80) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '???',
  `avatar_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '??',
  `cover_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????',
  `bio` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????????',
  `genre` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????',
  `region` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '??',
  `follower_count` bigint unsigned NOT NULL DEFAULT '0' COMMENT '???',
  `song_count` int NOT NULL DEFAULT '0' COMMENT '???',
  `album_count` int NOT NULL DEFAULT '0' COMMENT '???',
  `pinyin` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '???????',
  `initials` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????????',
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_name` (`name`),
  UNIQUE KEY `uk_user_id` (`user_id`),
  KEY `idx_genre` (`genre`)
) ENGINE=InnoDB AUTO_INCREMENT=105 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='??????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `music_album`
--

DROP TABLE IF EXISTS `music_album`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `music_album` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `name` varchar(120) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '???',
  `artist_id` bigint unsigned DEFAULT NULL COMMENT '??ID?cre_singer_info.id?',
  `cover_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '??',
  `release_date` date DEFAULT NULL COMMENT '????',
  `description` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '??',
  `publish_status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/UNPUBLISHED',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_artist` (`artist_id`),
  KEY `idx_status` (`publish_status`)
) ENGINE=InnoDB AUTO_INCREMENT=23 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='??';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `music_category`
--

DROP TABLE IF EXISTS `music_category`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `music_category` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `name` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '????? ??/??/???',
  `parent_id` bigint unsigned DEFAULT NULL COMMENT '????NULL ????',
  `level` tinyint NOT NULL DEFAULT '1' COMMENT '???1/2/3',
  `sort_no` int NOT NULL DEFAULT '0' COMMENT '??',
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_parent_name` (`parent_id`,`name`),
  KEY `idx_parent` (`parent_id`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `music_lyric`
--

DROP TABLE IF EXISTS `music_lyric`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `music_lyric` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `song_id` bigint unsigned NOT NULL COMMENT '??ID',
  `content` mediumtext COLLATE utf8mb4_unicode_ci COMMENT 'LRC ??',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_song` (`song_id`)
) ENGINE=InnoDB AUTO_INCREMENT=109 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='??';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `music_song`
--

DROP TABLE IF EXISTS `music_song`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `music_song` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `title` varchar(120) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '??',
  `subtitle` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '???',
  `artist_id` bigint unsigned DEFAULT NULL COMMENT '??ID',
  `artist_name` varchar(80) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????????????',
  `album_id` bigint unsigned DEFAULT NULL COMMENT '??ID',
  `album_name` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '???????',
  `category_id` bigint unsigned DEFAULT NULL COMMENT '????ID?music_category.id?',
  `genre` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????? Redis ?????',
  `language` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '语种（SRS CRE-02）',
  `cover_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '??',
  `audio_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????',
  `duration` int NOT NULL DEFAULT '0' COMMENT '?????',
  `release_date` date DEFAULT NULL COMMENT '????',
  `play_count` bigint unsigned NOT NULL DEFAULT '0' COMMENT '???',
  `favorite_count` bigint unsigned NOT NULL DEFAULT '0' COMMENT '???',
  `vip_only` tinyint(1) NOT NULL DEFAULT '0' COMMENT 'VIP ???????? Redis ? SongVO.vipOnly?',
  `song_level` tinyint NOT NULL DEFAULT '0' COMMENT '曲目级别：0 免费/1 会员/2 超级会员/3 收费单曲（SRS song_level）',
  `price_coin` bigint unsigned NOT NULL DEFAULT '0' COMMENT '收费单曲价格（星币，song_level=3 时有效）',
  `free_trial_seconds` int NOT NULL DEFAULT '30' COMMENT '每首歌试听时长（秒，默认 30）',
  `track_no` int NOT NULL DEFAULT '1' COMMENT '?????',
  `pinyin` varchar(160) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????????',
  `initials` varchar(60) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '?????????',
  `has_lyric` tinyint(1) NOT NULL DEFAULT '1' COMMENT '?????',
  `review_status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING/APPROVED/REJECTED',
  `publish_status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/UNPUBLISHED',
  `freeze_status` tinyint NOT NULL DEFAULT '0' COMMENT '冻结状态：0 正常/1 已冻结',
  `freeze_reason` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '冻结原因',
  `freeze_time` datetime DEFAULT NULL COMMENT '冻结时间',
  `freeze_by` bigint unsigned DEFAULT NULL COMMENT '冻结操作人',
  `audit_remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????????',
  `create_by` bigint unsigned DEFAULT NULL COMMENT '???',
  `update_by` bigint unsigned DEFAULT NULL COMMENT '?????',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status` (`review_status`,`publish_status`),
  KEY `idx_artist` (`artist_id`),
  KEY `idx_album` (`album_id`),
  KEY `idx_category` (`category_id`)
) ENGINE=InnoDB AUTO_INCREMENT=215 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='??????/?????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `music_song_ai_audit`
--

DROP TABLE IF EXISTS `music_song_ai_audit`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `music_song_ai_audit` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `level` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'SKIPPED' COMMENT 'SAFE/SUSPECT/VIOLATION/SKIPPED',
  `reason` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '审核结论说明',
  `categories` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '违规类别，逗号分隔',
  `hit_word` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '命中的敏感词',
  `transcript` text COLLATE utf8mb4_unicode_ci COMMENT '语音识别转写文本',
  `source` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '审核依据：STT/TITLE_LYRIC/SENSITIVE/NONE',
  `model` varchar(80) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '审核模型',
  `latency_ms` int DEFAULT NULL COMMENT '审核耗时（毫秒）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_song_time` (`song_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=36 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='歌曲 AI 审核记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `music_song_audit`
--

DROP TABLE IF EXISTS `music_song_audit`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `music_song_audit` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `song_id` bigint unsigned NOT NULL COMMENT '??ID',
  `action` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'SUBMIT/APPROVE/REJECT/PUBLISH/UNPUBLISH',
  `from_review_status` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `to_review_status` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `from_publish_status` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `to_publish_status` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `operator_id` bigint unsigned DEFAULT NULL COMMENT '???',
  `operator_name` varchar(80) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '??????',
  `remark` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '??/????',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_song_time` (`song_id`,`create_time`),
  KEY `idx_action` (`action`)
) ENGINE=InnoDB AUTO_INCREMENT=452 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='????/????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `music_song_tag`
--

DROP TABLE IF EXISTS `music_song_tag`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `music_song_tag` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `song_id` bigint unsigned NOT NULL COMMENT '??ID',
  `tag_name` varchar(30) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '???',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_song_tag` (`song_id`,`tag_name`),
  KEY `idx_tag` (`tag_name`)
) ENGINE=InnoDB AUTO_INCREMENT=221 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pl_playlist_favorite`
--

DROP TABLE IF EXISTS `pl_playlist_favorite`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pl_playlist_favorite` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '???ID',
  `playlist_id` bigint unsigned NOT NULL COMMENT '?????ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_playlist` (`user_id`,`playlist_id`),
  KEY `idx_playlist` (`playlist_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='??????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `rec_listen_report`
--

DROP TABLE IF EXISTS `rec_listen_report`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `rec_listen_report` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `week_start` date NOT NULL COMMENT '区间开始日',
  `week_end` date NOT NULL COMMENT '区间结束日',
  `play_count` int NOT NULL DEFAULT '0' COMMENT '播放次数',
  `completed_count` int NOT NULL DEFAULT '0' COMMENT '完整听完次数',
  `total_seconds` bigint NOT NULL DEFAULT '0' COMMENT '总时长（秒）',
  `unique_songs` int NOT NULL DEFAULT '0' COMMENT '不同歌曲数',
  `unique_artists` int NOT NULL DEFAULT '0' COMMENT '不同歌手数',
  `top_song_id` bigint unsigned DEFAULT NULL COMMENT '播放最多歌曲',
  `top_artist_id` bigint unsigned DEFAULT NULL COMMENT '播放最多歌手',
  `top_genre` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '最常听曲风',
  `summary_json` text COLLATE utf8mb4_unicode_ci COMMENT '完整周报快照',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_week` (`user_id`,`week_start`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='周听歌报告快照（SVC-10）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `rec_recommend_record`
--

DROP TABLE IF EXISTS `rec_recommend_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `rec_recommend_record` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `song_id` bigint unsigned NOT NULL COMMENT '被推荐的歌曲ID',
  `scene` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'GUESS' COMMENT 'GUESS/PLAYLIST/HOME',
  `batch_id` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '曝光批次',
  `position` int NOT NULL DEFAULT '0' COMMENT '批次内位置',
  `clicked` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否点击/播放',
  `played` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否真的播放',
  `click_time` datetime DEFAULT NULL COMMENT '点击时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '曝光时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`,`create_time`),
  KEY `idx_song_time` (`song_id`,`create_time`),
  KEY `idx_batch` (`batch_id`)
) ENGINE=InnoDB AUTO_INCREMENT=1539 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='推荐曝光/点击记录（SVC-10）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `rec_user_preference`
--

DROP TABLE IF EXISTS `rec_user_preference`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `rec_user_preference` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `top_genre` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '权重最高的曲风',
  `genre_json` text COLLATE utf8mb4_unicode_ci COMMENT '曲风权重 JSON',
  `play_count` int NOT NULL DEFAULT '0' COMMENT '窗口内播放次数',
  `favorite_count` int NOT NULL DEFAULT '0' COMMENT '窗口内收藏数',
  `window_days` smallint NOT NULL DEFAULT '30' COMMENT '统计窗口天数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user` (`user_id`),
  KEY `idx_top_genre` (`top_genre`)
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户偏好（SVC-10）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `schema_migrations`
--

DROP TABLE IF EXISTS `schema_migrations`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `schema_migrations` (
  `version` varchar(190) NOT NULL,
  `applied_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='????????????scripts/apply-migrations.ps1 ???';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_achievement`
--

DROP TABLE IF EXISTS `t_achievement`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_achievement` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `code` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '唯一编码',
  `name` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '成就名称',
  `description` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '说明',
  `icon` varchar(30) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '前端图标名',
  `metric` varchar(30) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '统计口径：PLAY_COUNT/LISTEN_MINUTES/FAVORITE_COUNT/COMMENT_COUNT/GENRE_COUNT/ARTIST_COUNT',
  `threshold` bigint unsigned NOT NULL DEFAULT '0' COMMENT '解锁门槛',
  `sort_no` int NOT NULL DEFAULT '0' COMMENT '排序',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_code` (`code`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='成就定义';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_ad_click_record`
--

DROP TABLE IF EXISTS `t_ad_click_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_ad_click_record` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `ad_id` bigint unsigned NOT NULL COMMENT '广告ID',
  `user_id` bigint unsigned NOT NULL COMMENT '点击用户ID',
  `song_id` bigint unsigned DEFAULT NULL COMMENT '点击时所在歌曲ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ad_time` (`ad_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='广告点击记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_ad_material`
--

DROP TABLE IF EXISTS `t_ad_material`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_ad_material` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `title` varchar(80) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '广告标题',
  `advertiser` varchar(80) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '广告主',
  `cover_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '素材图',
  `video_url` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '广告视频地址（后台本地上传）',
  `link_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '点击跳转地址',
  `duration_seconds` int NOT NULL DEFAULT '15' COMMENT '观看时长（秒，最少 15）',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
  `weight` int NOT NULL DEFAULT '1' COMMENT '权重（越大越容易被选中）',
  `ad_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'REWARD' COMMENT 'REWARD/BANNER/SPLASH',
  `budget_coin` bigint unsigned NOT NULL DEFAULT '0' COMMENT '投放预算（星币，按每次观看 1 星币计；0=不限）',
  `start_time` datetime DEFAULT NULL COMMENT '投放开始时间',
  `end_time` datetime DEFAULT NULL COMMENT '投放结束时间',
  `create_by` bigint unsigned DEFAULT NULL COMMENT '创建人',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB AUTO_INCREMENT=22 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='广告素材';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_ad_play_record`
--

DROP TABLE IF EXISTS `t_ad_play_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_ad_play_record` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `ad_id` bigint unsigned NOT NULL COMMENT '广告ID',
  `user_id` bigint unsigned NOT NULL COMMENT '观看用户ID',
  `song_id` bigint unsigned DEFAULT NULL COMMENT '观看时所在歌曲ID',
  `watched_seconds` int NOT NULL DEFAULT '0' COMMENT '本次实际观看秒数',
  `counted` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否计入有效播放（观看满 15 秒=1）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_ad_time` (`ad_id`,`create_time`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='广告播放记录（满15秒才计一次有效播放）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_ad_view_record`
--

DROP TABLE IF EXISTS `t_ad_view_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_ad_view_record` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '观看用户',
  `song_id` bigint unsigned NOT NULL COMMENT '解锁的歌曲',
  `ad_id` bigint unsigned DEFAULT NULL COMMENT '广告ID',
  `watched_seconds` int NOT NULL DEFAULT '0' COMMENT '实际观看秒数',
  `unlock_expire_time` datetime NOT NULL COMMENT '解锁过期时间（1 小时）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_song_time` (`user_id`,`song_id`,`create_time`),
  KEY `idx_expire` (`unlock_expire_time`)
) ENGINE=InnoDB AUTO_INCREMENT=50 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='广告观看与单曲解锁记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_appeal`
--

DROP TABLE IF EXISTS `t_appeal`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_appeal` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '申诉用户ID',
  `ban_reason` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '封禁原因快照（提交时记录）',
  `reason` varchar(500) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '申诉理由（10-500 字）',
  `evidence_urls` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '凭证图片URL（JSON 数组，最多 3 张）',
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  `reject_reason` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '驳回理由',
  `handler_id` bigint unsigned DEFAULT NULL COMMENT '处理人（管理员）ID',
  `handle_time` datetime DEFAULT NULL COMMENT '处理时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user` (`user_id`),
  KEY `idx_status_time` (`status`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='封禁申诉表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_audit_log`
--

DROP TABLE IF EXISTS `t_audit_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_audit_log` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `operator_id` bigint unsigned DEFAULT NULL COMMENT '操作人用户ID',
  `operator_name` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '操作人用户名快照',
  `action` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '动作：BAN_USER/UNBAN_USER/HANDLE_APPEAL/PUBLISH_ANNOUNCEMENT',
  `target_type` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '对象类型：USER/APPEAL/NOTICE',
  `target_id` bigint unsigned DEFAULT NULL COMMENT '对象ID',
  `detail` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '操作详情',
  `ip` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '操作来源 IP（尽力记录）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_operator_time` (`operator_id`,`create_time`),
  KEY `idx_action_time` (`action`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=31 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='后台操作审计日志表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_coin_order`
--

DROP TABLE IF EXISTS `t_coin_order`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_coin_order` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `order_no` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '订单号（COIN 前缀=充值，WD 前缀=提现）',
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'RECHARGE/WITHDRAW',
  `account_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'WALLET' COMMENT '资金来源：WALLET 星币钱包 / REWARD 签到收益',
  `coins` bigint NOT NULL COMMENT '星币数量',
  `amount` decimal(10,2) NOT NULL COMMENT '对应金额（元，1 元 = 100 星币）',
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/CANCELLED',
  `channel` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'ALIPAY/WXPAY(MOCK 表示模拟)',
  `trade_no` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '第三方交易号',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `pay_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=241 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='星币充值/提现订单';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_comment`
--

DROP TABLE IF EXISTS `t_comment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_comment` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `user_id` bigint unsigned NOT NULL COMMENT '评论用户ID',
  `root_id` bigint unsigned DEFAULT NULL COMMENT '根评论ID，null 表示根评论',
  `reply_to_user_id` bigint unsigned DEFAULT NULL COMMENT '回复目标用户',
  `content` varchar(500) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '评论内容（1-500 字）',
  `like_count` int NOT NULL DEFAULT '0' COMMENT '点赞数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_song_root_time` (`song_id`,`root_id`,`create_time`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=165 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='歌曲评论/论坛';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_comment_like`
--

DROP TABLE IF EXISTS `t_comment_like`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_comment_like` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `comment_id` bigint unsigned NOT NULL COMMENT '评论ID',
  `user_id` bigint unsigned NOT NULL COMMENT '点赞用户ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_comment_user` (`comment_id`,`user_id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=50 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='评论点赞';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_favorite`
--

DROP TABLE IF EXISTS `t_favorite`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_favorite` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_song` (`user_id`,`song_id`),
  KEY `idx_song` (`song_id`)
) ENGINE=InnoDB AUTO_INCREMENT=87 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='收藏表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_gift`
--

DROP TABLE IF EXISTS `t_gift`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_gift` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '礼物名称',
  `icon` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '礼物图标（emoji 或图片地址）',
  `price_coin` bigint unsigned NOT NULL DEFAULT '0' COMMENT '单价（星币）',
  `description` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '礼物说明',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
  `sort_no` int NOT NULL DEFAULT '0' COMMENT '排序号（越小越靠前）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status_sort` (`status`,`sort_no`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='打赏礼物目录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_listen_room`
--

DROP TABLE IF EXISTS `t_listen_room`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_listen_room` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `room_no` varchar(8) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '????6 ????????',
  `owner_id` bigint unsigned NOT NULL COMMENT '??',
  `title` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '????',
  `song_id` bigint unsigned DEFAULT NULL COMMENT '????????ID',
  `playing` tinyint NOT NULL DEFAULT '0' COMMENT '1 ??? / 0 ??',
  `position_sec` int NOT NULL DEFAULT '0' COMMENT '???????',
  `state_time` datetime DEFAULT NULL COMMENT '????????',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
  `member_limit` int NOT NULL DEFAULT '12' COMMENT '房间人数上限（房主可调，2~12）',
  `playlist_id` bigint unsigned DEFAULT NULL COMMENT '绑定的歌单ID（NULL 表示单曲模式）',
  `playlist_title` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '歌单名称',
  `playlist_song_ids` text COLLATE utf8mb4_unicode_ci COMMENT '歌单歌曲ID（逗号分隔，按播放顺序）',
  `playlist_index` int NOT NULL DEFAULT '0' COMMENT '当前播放到第几首（从 0 开始）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_room_no` (`room_no`),
  KEY `idx_owner_status` (`owner_id`,`status`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='??????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_listen_room_event`
--

DROP TABLE IF EXISTS `t_listen_room_event`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_listen_room_event` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `room_id` bigint unsigned NOT NULL,
  `user_id` bigint unsigned DEFAULT NULL,
  `action` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'JOIN/LEAVE/SONG/INVITE/CLOSE',
  `detail` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_room_id` (`room_id`,`id`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='????????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_listen_room_member`
--

DROP TABLE IF EXISTS `t_listen_room_member`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_listen_room_member` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `room_id` bigint unsigned NOT NULL,
  `user_id` bigint unsigned NOT NULL,
  `join_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `last_active_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '??????????????',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_room_user` (`room_id`,`user_id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='????????';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_moment`
--

DROP TABLE IF EXISTS `t_moment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_moment` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '发布人（歌手账号）',
  `singer_id` bigint unsigned NOT NULL COMMENT '所属歌手',
  `singer_name` varchar(80) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '歌手名快照',
  `content` varchar(500) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '正文（1~500 字）',
  `images` varchar(2000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '图片地址，逗号分隔，最多 9 张',
  `media_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'IMAGE' COMMENT '媒体类型：IMAGE 图文 / VIDEO 视频',
  `video_url` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '视频地址（媒体类型为 VIDEO 时必填）',
  `song_id` bigint unsigned DEFAULT NULL COMMENT '关联歌曲',
  `song_title` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联歌曲名快照',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PUBLISHED/DELETED',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_singer_time` (`singer_id`,`create_time`),
  KEY `idx_user_time` (`user_id`,`create_time`),
  KEY `idx_status_time` (`status`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=30 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='歌手动态';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_notice`
--

DROP TABLE IF EXISTS `t_notice`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_notice` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `title` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '公告标题',
  `content` varchar(2000) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '公告内容',
  `notice_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'system' COMMENT 'system/activity/audit/vip/interact',
  `target_group` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'ALL' COMMENT 'ALL/USER/CREATOR/SPECIFIED',
  `target_user_ids` varchar(4000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '指定用户ID，逗号分隔（最多 500 人）',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED',
  `expire_days` int NOT NULL DEFAULT '0' COMMENT '有效期天数，0=长期',
  `publisher_id` bigint unsigned DEFAULT NULL COMMENT '发布管理员',
  `publish_time` datetime DEFAULT NULL COMMENT '发布时间',
  `delivered` int NOT NULL DEFAULT '0' COMMENT '实际送达人数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status_time` (`status`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='平台公告/信息推送';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_notification`
--

DROP TABLE IF EXISTS `t_notification`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_notification` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `receiver_id` bigint unsigned NOT NULL COMMENT '接收人ID',
  `sender_id` bigint unsigned DEFAULT NULL COMMENT '发送人ID（系统公告为 NULL）',
  `receiver_role` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'USER' COMMENT '接收者角色 USER/ADMIN（预留管理员待办通知）',
  `type` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '消息类型 reply/like/system/admin_appeal/admin_report',
  `category` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'interact' COMMENT '分类 interact=互动 system=系统通知',
  `title` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '消息标题（公告标题等）',
  `content` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '消息内容（被回复/被点赞的评论原文快照）',
  `biz_id` bigint unsigned DEFAULT NULL COMMENT '关联业务ID（评论ID等）',
  `notice_id` bigint unsigned DEFAULT NULL COMMENT '关联公告ID（t_notice.id，公告撤回）',
  `song_id` bigint unsigned DEFAULT NULL COMMENT '关联歌曲ID（用于跳转歌曲页面）',
  `is_read` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否已读',
  `is_deleted` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否已删除（逻辑删除）',
  `is_recalled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否已撤回',
  `recall_time` datetime DEFAULT NULL COMMENT '撤回时间',
  `expire_time` datetime DEFAULT NULL COMMENT '过期时间（公告有效期，NULL 表示永不过期）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_receiver_cat_time` (`receiver_id`,`category`,`create_time`),
  KEY `idx_receiver_read` (`receiver_id`,`is_read`),
  KEY `idx_type_biz` (`type`,`biz_id`),
  KEY `idx_notice` (`notice_id`)
) ENGINE=InnoDB AUTO_INCREMENT=132 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='站内消息通知';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_pay_refund`
--

DROP TABLE IF EXISTS `t_pay_refund`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_pay_refund` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `refund_no` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '退款单号',
  `order_no` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '原充值单号',
  `user_id` bigint unsigned NOT NULL,
  `channel` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'ALIPAY / WXPAY / MOCK',
  `amount` decimal(10,2) NOT NULL COMMENT '退款金额（元）',
  `coins` bigint unsigned NOT NULL COMMENT '扣回的星币',
  `reason` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '退款原因',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED',
  `channel_refund_no` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '渠道退款单号',
  `operator_id` bigint unsigned DEFAULT NULL COMMENT '发起人（用户本人或管理员）',
  `admin_refund` tinyint NOT NULL DEFAULT '0' COMMENT '1=管理员代退（忽略 7 天与余额校验）',
  `message` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '失败原因/渠道返回',
  `refund_time` datetime DEFAULT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_refund_no` (`refund_no`),
  KEY `idx_order_no` (`order_no`),
  KEY `idx_user_time` (`user_id`,`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='交易退款单（pay_refund）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_play_download_record`
--

DROP TABLE IF EXISTS `t_play_download_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_play_download_record` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `expire_time` datetime DEFAULT NULL COMMENT '离线有效期截止时间(VIP 30天/普通7天；已购单曲 NULL=永久)',
  `quality` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'STANDARD' COMMENT '音质档位：STANDARD/HQ/LOSSLESS',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_song` (`user_id`,`song_id`),
  KEY `idx_expire` (`expire_time`)
) ENGINE=InnoDB AUTO_INCREMENT=26 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='歌曲下载记录表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_play_history`
--

DROP TABLE IF EXISTS `t_play_history`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_play_history` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `action_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PLAY' COMMENT 'PLAY/FAVORITE/LIKE',
  `is_completed` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否听完',
  `play_duration` int NOT NULL DEFAULT '0' COMMENT '实际播放时长(秒)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_song` (`user_id`,`song_id`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=425 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='播放行为记录表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_play_progress`
--

DROP TABLE IF EXISTS `t_play_progress`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_play_progress` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `position_sec` int NOT NULL DEFAULT '0' COMMENT '已播放位置(秒)',
  `duration_sec` int DEFAULT NULL COMMENT '歌曲总时长(秒)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_song` (`user_id`,`song_id`),
  KEY `idx_user_time` (`user_id`,`update_time`)
) ENGINE=InnoDB AUTO_INCREMENT=31 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='播放进度持久化表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_playlist`
--

DROP TABLE IF EXISTS `t_playlist`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_playlist` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '创建者ID',
  `name` varchar(30) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '歌单名',
  `description` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '简介',
  `cover_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '封面',
  `is_public` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否公开',
  `play_count` bigint unsigned NOT NULL DEFAULT '0' COMMENT '播放次数',
  `song_count` int NOT NULL DEFAULT '0' COMMENT '歌曲数',
  `favorite_count` bigint unsigned NOT NULL DEFAULT '0' COMMENT '???????????? pl_playlist_favorite?',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=71 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='歌单表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_playlist_song`
--

DROP TABLE IF EXISTS `t_playlist_song`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_playlist_song` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `playlist_id` bigint unsigned NOT NULL COMMENT '歌单ID',
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `sort_order` int NOT NULL DEFAULT '0' COMMENT '排序',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_playlist_song` (`playlist_id`,`song_id`),
  KEY `idx_song` (`song_id`),
  CONSTRAINT `fk_playlist_song_playlist` FOREIGN KEY (`playlist_id`) REFERENCES `t_playlist` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=119 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='歌单歌曲关联表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_promotion_apply`
--

DROP TABLE IF EXISTS `t_promotion_apply`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_promotion_apply` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '申请人（歌手账号）',
  `singer_id` bigint unsigned NOT NULL COMMENT '所属歌手',
  `title` varchar(80) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '委托标题',
  `song_id` bigint unsigned NOT NULL COMMENT '推广歌曲',
  `song_title` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '歌曲名快照',
  `budget_coin` bigint unsigned NOT NULL DEFAULT '0' COMMENT '推广预算（星币）',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  `note` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '歌手填写的说明',
  `handle_note` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '审核备注',
  `operator_id` bigint unsigned DEFAULT NULL COMMENT '审核人',
  `handle_time` datetime DEFAULT NULL COMMENT '审核时间',
  `trade_no` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '钱包扣费流水号（驳回退款复用）',
  `start_date` date DEFAULT NULL COMMENT '投放开始日期',
  `end_date` date DEFAULT NULL COMMENT '投放结束日期',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status_id` (`status`,`id`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=27 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='推广委托';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_recharge_promotion`
--

DROP TABLE IF EXISTS `t_recharge_promotion`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_recharge_promotion` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '活动名称',
  `min_coins` int unsigned NOT NULL COMMENT '满足条件的最低充值星币数',
  `bonus_coins` int unsigned NOT NULL COMMENT '赠送星币数',
  `start_time` datetime DEFAULT NULL COMMENT '开始时间（NULL 立即生效）',
  `end_time` datetime DEFAULT NULL COMMENT '结束时间（NULL 长期有效）',
  `enabled` tinyint NOT NULL DEFAULT '1' COMMENT '0 停用 / 1 启用',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_enabled_min` (`enabled`,`min_coins`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='充值赠送活动';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_report`
--

DROP TABLE IF EXISTS `t_report`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_report` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `reporter_id` bigint unsigned NOT NULL COMMENT '举报人ID',
  `reporter_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '举报人用户名快照',
  `target_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '被举报对象类型：SONG/COMMENT/USER',
  `target_id` bigint unsigned NOT NULL COMMENT '被举报对象ID',
  `target_title` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '被举报对象标题快照',
  `target_user_id` bigint unsigned DEFAULT NULL COMMENT '被举报对象作者ID',
  `reason` varchar(24) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '举报原因：INFRINGE/PORN/ABUSE/SPAM/ILLEGAL/OTHER',
  `detail` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '补充说明',
  `evidence_urls` varchar(1000) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '举证材料图片地址，逗号分隔（最多 3 张）',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING待处理/VERIFYING核实中/ACCEPTED已受理/REJECTED已驳回/MERGED已合并',
  `handler_id` bigint unsigned DEFAULT NULL COMMENT '处理人ID',
  `handle_note` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '处理备注',
  `handle_time` datetime DEFAULT NULL COMMENT '处理时间',
  `merge_into_id` bigint unsigned DEFAULT NULL COMMENT '并入的主工单ID（合并处理）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status_id` (`status`,`id`),
  KEY `idx_reporter_time` (`reporter_id`,`create_time`),
  KEY `idx_target` (`target_type`,`target_id`)
) ENGINE=InnoDB AUTO_INCREMENT=44 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='内容举报工单';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_reward_account`
--

DROP TABLE IF EXISTS `t_reward_account`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_reward_account` (
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `balance` bigint NOT NULL DEFAULT '0' COMMENT '签到收益余额（星币）',
  `total_earned` bigint NOT NULL DEFAULT '0' COMMENT '累计获得（星币）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户签到收益账户（与星币钱包分离）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_reward_tx`
--

DROP TABLE IF EXISTS `t_reward_tx`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_reward_tx` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'SIGNIN 签到入账 / WITHDRAW 提现扣减',
  `coins` bigint NOT NULL COMMENT '变动星币数（入账为正、提现为负）',
  `balance_after` bigint NOT NULL DEFAULT '0' COMMENT '变动后签到收益余额',
  `biz_no` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '业务流水号（签到按用户+日期幂等）',
  `remark` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '说明',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`,`create_time`),
  KEY `idx_biz_no` (`biz_no`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='签到收益流水';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_sensitive_hit`
--

DROP TABLE IF EXISTS `t_sensitive_hit`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_sensitive_hit` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned DEFAULT NULL COMMENT '触发用户',
  `scene` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '场景：COMMENT/MOMENT/PROFILE/MESSAGE',
  `hit_word` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '命中的词',
  `excerpt` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内容片段（截断）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`,`create_time`),
  KEY `idx_scene_time` (`scene`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=60 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='敏感词命中记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_sensitive_word`
--

DROP TABLE IF EXISTS `t_sensitive_word`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_sensitive_word` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `word` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '敏感词',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否启用',
  `create_by` bigint unsigned DEFAULT NULL COMMENT '创建人（管理员）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_word` (`word`)
) ENGINE=InnoDB AUTO_INCREMENT=14 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='敏感词库';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_share_rule`
--

DROP TABLE IF EXISTS `t_share_rule`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_share_rule` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `rule_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '收入类型：TIP 打赏 / PURCHASE 购曲 / MEMBERSHIP 会员费 / AD 广告',
  `rule_name` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '规则名称',
  `rate_percent` int NOT NULL DEFAULT '50' COMMENT '创作者分成比例（0~100，百分数）',
  `description` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '规则说明',
  `update_by` bigint unsigned DEFAULT NULL COMMENT '最后修改人（管理员）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_rule_type` (`rule_type`)
) ENGINE=InnoDB AUTO_INCREMENT=39 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='收益分成规则';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_sign_in_record`
--

DROP TABLE IF EXISTS `t_sign_in_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_sign_in_record` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `sign_date` date NOT NULL COMMENT '签到日期',
  `reward_coins` bigint NOT NULL DEFAULT '0' COMMENT '本次奖励星币数（基础奖励 + 连续签到达标奖励）',
  `continuous_days` int NOT NULL DEFAULT '1' COMMENT '截至当天的连续签到天数',
  `sign_ip` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '签到来源 IP（风控留痕）',
  `reward_trans_no` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '奖励星币流水号（t_wallet_tx.biz_no）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_date` (`user_id`,`sign_date`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=68 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='每日签到记录表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_singer_income`
--

DROP TABLE IF EXISTS `t_singer_income`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_singer_income` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `singer_id` bigint unsigned NOT NULL COMMENT '收益归属歌手ID',
  `biz_type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '收入来源：TIP 打赏 / PURCHASE 购曲 / MEMBERSHIP 会员收听平分 / AD 广告分成',
  `biz_no` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '业务流水号（钱包流水号，幂等去重）',
  `coins` bigint unsigned NOT NULL DEFAULT '0' COMMENT '收入星币数',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待结算/SETTLED 已结算/WITHDRAWN 已提现',
  `bill_month` varchar(7) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '账期 yyyy-MM',
  `settle_batch` varchar(32) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '结算批次号',
  `settle_time` datetime DEFAULT NULL COMMENT '结算时间',
  `remark` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '分成口径说明（如会员收听占比）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_singer_month` (`singer_id`,`bill_month`),
  KEY `idx_status_month` (`status`,`bill_month`),
  KEY `idx_biz_no` (`biz_no`)
) ENGINE=InnoDB AUTO_INCREMENT=124 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='歌手收益账单';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_social_message`
--

DROP TABLE IF EXISTS `t_social_message`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_social_message` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `from_id` bigint unsigned NOT NULL COMMENT '发送者',
  `to_id` bigint unsigned NOT NULL COMMENT '接收者',
  `content` varchar(500) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '私信内容（图片消息存 URL）',
  `type` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'TEXT' COMMENT '消息类型：TEXT / IMAGE',
  `read_flag` tinyint NOT NULL DEFAULT '0' COMMENT '0 未读 / 1 已读',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_conv` (`from_id`,`to_id`,`id`),
  KEY `idx_to_read` (`to_id`,`read_flag`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户私信';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_social_session`
--

DROP TABLE IF EXISTS `t_social_session`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_social_session` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '会话归属人',
  `peer_id` bigint unsigned NOT NULL COMMENT '对话方',
  `last_message_id` bigint unsigned DEFAULT NULL,
  `last_content` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '最后一条消息摘要',
  `last_from_me` tinyint NOT NULL DEFAULT '0' COMMENT '1=最后一条是我发的',
  `last_time` datetime DEFAULT NULL,
  `unread` int NOT NULL DEFAULT '0' COMMENT '未读数',
  `pinned` tinyint NOT NULL DEFAULT '0' COMMENT '置顶',
  `muted` tinyint NOT NULL DEFAULT '0' COMMENT '免打扰',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_peer` (`user_id`,`peer_id`),
  KEY `idx_user_time` (`user_id`,`last_time`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='私信会话（soc_chat_session）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_song_purchase`
--

DROP TABLE IF EXISTS `t_song_purchase`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_song_purchase` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '购买人ID',
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `price_coin` bigint unsigned NOT NULL DEFAULT '0' COMMENT '成交价格（星币）',
  `trade_no` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '钱包流水号（t_wallet_tx.biz_no）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_song` (`user_id`,`song_id`),
  KEY `idx_song` (`song_id`)
) ENGINE=InnoDB AUTO_INCREMENT=91 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='收费单曲购买记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_stat_daily`
--

DROP TABLE IF EXISTS `t_stat_daily`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_stat_daily` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `stat_date` date NOT NULL COMMENT '统计日期',
  `new_users` bigint unsigned NOT NULL DEFAULT '0' COMMENT '新增用户',
  `active_users` bigint unsigned NOT NULL DEFAULT '0' COMMENT '活跃用户（当天有播放）',
  `play_count` bigint unsigned NOT NULL DEFAULT '0' COMMENT '播放次数',
  `recharge_amount` decimal(10,2) NOT NULL DEFAULT '0.00' COMMENT '星币充值收入（元）',
  `vip_amount` decimal(10,2) NOT NULL DEFAULT '0.00' COMMENT '会员订单收入（元）',
  `tip_coins` bigint unsigned NOT NULL DEFAULT '0' COMMENT '打赏总额（星币）',
  `purchase_count` bigint unsigned NOT NULL DEFAULT '0' COMMENT '收费单曲成交笔数',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_stat_date` (`stat_date`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='平台日统计快照';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_tip`
--

DROP TABLE IF EXISTS `t_tip`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_tip` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `from_user_id` bigint unsigned NOT NULL COMMENT '打赏人ID',
  `from_user_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '打赏人昵称快照（送礼播报展示）',
  `singer_id` bigint unsigned NOT NULL COMMENT '被打赏歌手ID（cre_singer_info.id）',
  `song_id` bigint unsigned DEFAULT NULL COMMENT '关联歌曲ID（可选）',
  `coins` bigint unsigned NOT NULL COMMENT '打赏星币数',
  `gift_id` bigint unsigned DEFAULT NULL COMMENT '礼物ID（SRS SET-01 礼物目录）',
  `gift_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '礼物名称快照',
  `quantity` int NOT NULL DEFAULT '1' COMMENT '礼物数量 1~99',
  `remark` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '留言',
  `reply_content` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '歌手/送礼人的感谢回复',
  `reply_by` bigint unsigned DEFAULT NULL COMMENT '回复人用户ID',
  `reply_by_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '回复人昵称快照',
  `reply_time` datetime DEFAULT NULL COMMENT '回复时间',
  `trade_no` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '钱包流水号（t_wallet_tx.biz_no）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_singer_time` (`singer_id`,`create_time`),
  KEY `idx_from_time` (`from_user_id`,`create_time`),
  KEY `idx_song` (`song_id`),
  KEY `idx_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=82 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='打赏歌手记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_user`
--

DROP TABLE IF EXISTS `t_user`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_user` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `user_no` varchar(12) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '????ID????????? 8 ????????',
  `username` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '用户名',
  `password` varchar(100) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'BCrypt 密码',
  `password_set` tinyint(1) NOT NULL DEFAULT '1' COMMENT '????????????/?????????? 0????????????',
  `nickname` varchar(32) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '昵称',
  `avatar_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '头像',
  `signature` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '个性签名',
  `gender` varchar(10) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'UNKNOWN' COMMENT 'MALE/FEMALE/UNKNOWN',
  `birthday` date DEFAULT NULL COMMENT '生日',
  `email` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '邮箱',
  `phone` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '手机号',
  `role` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'USER' COMMENT 'USER/ADMIN',
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/BANNED/PERMANENT_BANNED',
  `ban_end_time` datetime DEFAULT NULL COMMENT '解封时间',
  `warning_count` int NOT NULL DEFAULT '0' COMMENT '违规警告次数',
  `vip_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/EXPERIENCE/VIP/SVIP',
  `vip_expire_time` datetime DEFAULT NULL COMMENT 'VIP 到期时间',
  `current_player_skin` bigint DEFAULT NULL COMMENT '当前播放器装扮',
  `current_profile_skin` bigint DEFAULT NULL COMMENT '当前主页装扮',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`),
  UNIQUE KEY `uk_email` (`email`),
  UNIQUE KEY `uk_phone` (`phone`),
  UNIQUE KEY `uk_user_no` (`user_no`)
) ENGINE=InnoDB AUTO_INCREMENT=195 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_user_achievement`
--

DROP TABLE IF EXISTS `t_user_achievement`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_user_achievement` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `achievement_id` bigint unsigned NOT NULL COMMENT '成就ID',
  `unlocked_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '解锁时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_achievement` (`user_id`,`achievement_id`),
  KEY `idx_user_time` (`user_id`,`unlocked_at`)
) ENGINE=InnoDB AUTO_INCREMENT=14 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户成就解锁记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_user_ban_record`
--

DROP TABLE IF EXISTS `t_user_ban_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_user_ban_record` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '被操作用户',
  `admin_id` bigint unsigned DEFAULT NULL COMMENT '操作管理员',
  `action` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'BAN / UNBAN',
  `days` int NOT NULL DEFAULT '0' COMMENT '封禁天数（0=永久；解封为 0）',
  `reason` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '封禁原因 / 解封备注',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户冻结解冻记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_user_dislike`
--

DROP TABLE IF EXISTS `t_user_dislike`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_user_dislike` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `song_id` bigint unsigned NOT NULL COMMENT '歌曲ID',
  `artist_id` bigint unsigned DEFAULT NULL COMMENT '歌手ID（提交时快照，用于歌手降权）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_song` (`user_id`,`song_id`),
  KEY `idx_user_artist_time` (`user_id`,`artist_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户负反馈（不感兴趣）表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_user_follow`
--

DROP TABLE IF EXISTS `t_user_follow`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_user_follow` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '关注者',
  `target_id` bigint unsigned NOT NULL COMMENT '被关注者',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_follow` (`user_id`,`target_id`),
  KEY `idx_target` (`target_id`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户关注关系';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_user_settings`
--

DROP TABLE IF EXISTS `t_user_settings`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_user_settings` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL,
  `notify_comment` tinyint(1) NOT NULL DEFAULT '1',
  `notify_like` tinyint(1) NOT NULL DEFAULT '1',
  `notify_follow` tinyint(1) NOT NULL DEFAULT '1',
  `notify_msg` tinyint(1) NOT NULL DEFAULT '1',
  `notify_system` tinyint(1) NOT NULL DEFAULT '1',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户设置表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_user_third_account`
--

DROP TABLE IF EXISTS `t_user_third_account`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_user_third_account` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `channel` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '收款渠道：ALIPAY/WECHAT/BANK',
  `bank_name` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '开户行（仅银行卡渠道，演示用途）',
  `account_name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '收款人姓名',
  `account_no` varchar(128) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '收款账号（展示时脱敏）',
  `is_default` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否默认账户（首个绑定自动设默认）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_channel_account` (`user_id`,`channel`,`account_no`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='第三方收款账户绑定表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_vip_order`
--

DROP TABLE IF EXISTS `t_vip_order`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_vip_order` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `order_no` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '订单号',
  `user_id` bigint unsigned NOT NULL,
  `plan_id` bigint NOT NULL,
  `plan_name` varchar(40) COLLATE utf8mb4_unicode_ci NOT NULL,
  `tier` varchar(10) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'VIP' COMMENT 'VIP（普通）/ SVIP（超级）',
  `days` int NOT NULL,
  `price` decimal(10,2) NOT NULL,
  `status` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/CANCELLED',
  `pay_method` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'MOCK',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `pay_time` datetime DEFAULT NULL,
  `trade_no` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '?????????? trade_no / ?? transaction_id?',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_order_no` (`order_no`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=70 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='VIP 订单表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_vip_plan`
--

DROP TABLE IF EXISTS `t_vip_plan`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_vip_plan` (
  `id` bigint unsigned NOT NULL COMMENT '套餐ID',
  `name` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '套餐名称',
  `tier` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'VIP' COMMENT 'VIP / SVIP',
  `days` int unsigned NOT NULL COMMENT '有效天数',
  `months` int unsigned NOT NULL DEFAULT '0' COMMENT '按月粒度 1/3/6/12，0 按天',
  `price` decimal(10,2) NOT NULL COMMENT '现价',
  `badge` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '角标',
  `recommended` tinyint NOT NULL DEFAULT '0' COMMENT '是否推荐',
  `enabled` tinyint NOT NULL DEFAULT '1' COMMENT '0 下架 / 1 在售',
  `sort` int NOT NULL DEFAULT '0' COMMENT '排序',
  `description` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '权益说明',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='VIP 套餐';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_vip_share`
--

DROP TABLE IF EXISTS `t_vip_share`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_vip_share` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `owner_id` bigint unsigned NOT NULL COMMENT '邀请人（VIP 持有者）',
  `partner_id` bigint unsigned DEFAULT NULL COMMENT '接受邀请的好友',
  `code` char(8) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '邀请码',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / ACTIVE / REVOKED',
  `accept_time` datetime DEFAULT NULL COMMENT '接受时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_code` (`code`),
  KEY `idx_owner` (`owner_id`,`status`),
  KEY `idx_partner` (`partner_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='VIP 亲密关系共享';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_wallet`
--

DROP TABLE IF EXISTS `t_wallet`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_wallet` (
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `balance` bigint NOT NULL DEFAULT '0' COMMENT '星币余额',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='星币钱包';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_wallet_tx`
--

DROP TABLE IF EXISTS `t_wallet_tx`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_wallet_tx` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '用户ID',
  `change_type` varchar(20) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'RECHARGE/SPEND/WITHDRAW/REFUND',
  `coins` bigint NOT NULL COMMENT '变动星币数（正数入账，负数出账）',
  `balance_after` bigint NOT NULL COMMENT '变动后余额',
  `biz_no` varchar(40) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '关联订单号',
  `remark` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=430 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='星币流水';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `t_withdraw_apply`
--

DROP TABLE IF EXISTS `t_withdraw_apply`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `t_withdraw_apply` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `user_id` bigint unsigned NOT NULL COMMENT '申请人（歌手账号）',
  `singer_id` bigint unsigned NOT NULL COMMENT '收益归属歌手ID',
  `coins` bigint unsigned NOT NULL COMMENT '提现星币数（1000/5000/10000）',
  `amount_yuan` bigint unsigned NOT NULL COMMENT '折算人民币（元）',
  `status` varchar(16) COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待打款/PAID 已打款/REJECTED 已驳回',
  `channel` varchar(16) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'ALIPAY/WXPAY/BANK',
  `account` varchar(120) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '收款账户快照',
  `note` varchar(200) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '处理备注',
  `operator_id` bigint unsigned DEFAULT NULL COMMENT '处理人（管理员）',
  `handle_time` datetime DEFAULT NULL COMMENT '处理时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_singer_time` (`singer_id`,`create_time`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB AUTO_INCREMENT=30 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='收益提现申请';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping routines for database 'fantasy_music'
--
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-11-16  3:58:04
