package com.fantasy.library.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户主页的乐评条目（跨服务补全歌曲标题 / 封面）。
 */
@Data
public class UserCommentVO implements Serializable {

    private Long id;

    private Long songId;

    private String songTitle;

    private String songCoverUrl;

    private String content;

    private Integer likeCount;

    /** 根评论ID：null 表示直接发的乐评，非空表示楼中楼回复 */
    private Long rootId;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
