package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 歌单收藏关系（SVC-04「歌单收藏关系维护」）。
 *
 * <p>表名按规格叫 pl_playlist_favorite，与既有 t_* 表并存：
 * 新表用规格命名，历史表保持不动，避免迁移风险。</p>
 */
@Data
@TableName("pl_playlist_favorite")
public class PlaylistFavorite {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 收藏人 */
    private Long userId;

    /** 被收藏的歌单 */
    private Long playlistId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
