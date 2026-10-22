package com.fantasy.library.dto;

import com.fantasy.common.model.SongVO;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 「猜你喜欢」推荐池（写入 Redis，1 小时有效）
 */
@Data
public class RecommendPool {

    private List<SongVO> songs = new ArrayList<>();

    /** GENRE / HOT */
    private String source = "HOT";

    private List<String> genres = new ArrayList<>();

    /** 构建时间（epoch 毫秒） */
    private long createdAt;
}
