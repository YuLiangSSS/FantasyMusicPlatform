package com.fantasy.music.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 打赏歌手请求（SRS SET-01） */
@Data
public class TipCreateRequest {

    /** 被打赏的歌手ID（cre_singer_info.id） */
    @NotNull(message = "请指定打赏对象")
    private Long singerId;

    /** 关联歌曲（可选） */
    private Long songId;

    /** 礼物ID（SRS SET-01）；传了礼物时金额按「单价 × 数量」计算 */
    private Long giftId;

    /** 礼物数量 1~99 */
    @Min(value = 1, message = "礼物数量至少 1 个")
    @Max(value = 99, message = "单次最多赠送 99 个礼物")
    private Integer quantity;

    /** 打赏星币数：1 ~ 100000；使用礼物时可不传 */
    @Min(value = 1, message = "打赏金额至少 1 星币")
    @Max(value = 100000, message = "单次打赏最多 100000 星币")
    private Long coins;

    @Size(max = 200, message = "留言最多 200 字")
    private String remark;
}
