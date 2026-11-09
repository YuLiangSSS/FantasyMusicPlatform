package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 推荐曝光/点击记录（SVC-10：rec_recommend_record，推荐效果回写）。
 *
 * <p>「猜你喜欢」每次展示一批就写一批曝光记录（带 batchId + 位置），
 * 用户点击/播放时把对应记录标记为 clicked，后续用 CTR 评估推荐效果。</p>
 */
@Data
@TableName("rec_recommend_record")
public class RecRecommendRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private Long songId;
    /** GUESS / PLAYLIST / HOME */
    private String scene;
    private String batchId;
    private Integer position;
    private Boolean clicked;
    private Boolean played;
    private LocalDateTime clickTime;
    private LocalDateTime createTime;
}
