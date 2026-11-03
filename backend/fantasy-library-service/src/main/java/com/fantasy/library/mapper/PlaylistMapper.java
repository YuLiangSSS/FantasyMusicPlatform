package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.Playlist;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PlaylistMapper extends BaseMapper<Playlist> {

    /**
     * 原子调整歌单歌曲数（下限 0）。
     * <p>必须用「数据库列自增」而不是「先查再写回」：并发加/删歌时两个请求会读到同一个 song_count，
     * 后写者覆盖前者，计数与 t_playlist_song 明细从此长期不一致且没有重算入口。</p>
     */
    @Update("UPDATE t_playlist SET song_count = GREATEST(song_count + #{delta}, 0) WHERE id = #{id}")
    int adjustSongCount(@Param("id") Long id, @Param("delta") int delta);

    /**
     * 原子调整歌单收藏数（SVC-04）。理由同 {@link #adjustSongCount}：
     * 并发收藏/取消时不能「先查再写回」，否则计数会互相覆盖。
     */
    @Update("UPDATE t_playlist SET favorite_count = GREATEST(favorite_count + #{delta}, 0) WHERE id = #{id}")
    int adjustFavoriteCount(@Param("id") Long id, @Param("delta") int delta);

    /** 播放数自增（SVC-04：歌单 play_count 之前只初始化、从不自增） */
    @Update("UPDATE t_playlist SET play_count = play_count + #{delta} WHERE id = #{id}")
    int adjustPlayCount(@Param("id") Long id, @Param("delta") int delta);
}
