package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 歌曲 AI 审核记录（音乐人提交审核时自动写入，平台只看记录和结果）。
 *
 * <p>一条记录对应一次自动审核：命中敏感词 / 大模型语义复核 / 语音识别转写文本等。
 * 只追加不修改，便于平台回溯。</p>
 */
@Data
@TableName("music_song_ai_audit")
public class SongAiAudit implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long songId;

    /** SAFE / SUSPECT / VIOLATION / SKIPPED */
    private String level;

    private String reason;

    /** 违规类别，逗号分隔 */
    private String categories;

    /** 命中的敏感词 */
    private String hitWord;

    /** 语音识别转写文本（未配置 STT 时为空） */
    private String transcript;

    /** 审核依据：STT / TITLE_LYRIC / SENSITIVE / NONE */
    private String source;

    private String model;

    private Integer latencyMs;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
