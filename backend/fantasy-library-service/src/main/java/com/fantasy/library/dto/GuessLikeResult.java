package com.fantasy.library.dto;

import com.fantasy.common.model.SongVO;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 「猜你喜欢」响应
 */
@Data
public class GuessLikeResult {

    /** 当前这一批推荐歌曲 */
    private List<SongVO> songs = new ArrayList<>();

    /** 召回来源：GENRE 基于流派偏好 / HOT 冷启动全站热门 */
    private String source = "HOT";

    /** 命中的偏好流派（source=GENRE 时有值） */
    private List<String> genres = new ArrayList<>();

    private int page = 1;

    private int size = 8;

    /** 推荐池总数 */
    private int total;

    /** 是否还有下一批 */
    private boolean hasMore;

    /** 本次结果是否直接命中了 Redis 缓存 */
    private boolean cached;
}
