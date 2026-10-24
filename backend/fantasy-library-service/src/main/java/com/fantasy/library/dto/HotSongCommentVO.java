package com.fantasy.library.dto;

import com.fantasy.common.model.SongVO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 热门讨论歌曲
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class HotSongCommentVO implements Serializable {

    /** 歌曲信息（由曲库服务补全） */
    private SongVO song;

    /** 该歌曲评论总数（含楼中楼回复） */
    private Long commentCount;
}
