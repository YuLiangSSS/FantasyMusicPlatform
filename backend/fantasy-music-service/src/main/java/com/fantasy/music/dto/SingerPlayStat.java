package com.fantasy.music.dto;

import lombok.Data;

/** 歌手当月播放统计（会员收听分成 / 广告分成共用，SRS SET-03） */
@Data
public class SingerPlayStat {

    private Long singerId;

    private Long plays;
}
