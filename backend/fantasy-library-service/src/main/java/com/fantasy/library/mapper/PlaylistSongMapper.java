package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.PlaylistSong;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface PlaylistSongMapper extends BaseMapper<PlaylistSong> {

    /**
     * 一次 SQL 重写整单排序（SVC-04）。
     *
     * <p>之前是逐条 UPDATE，500 首歌就要 500 次往返；这里用 CASE WHEN 批量更新。</p>
     */
    @Update("<script>"
            + "UPDATE t_playlist_song SET sort_order = CASE song_id "
            + "<foreach collection='songIds' item='sid' index='idx'>WHEN #{sid} THEN #{idx} + 1 </foreach>"
            + "ELSE sort_order END "
            + "WHERE playlist_id = #{playlistId} AND song_id IN "
            + "<foreach collection='songIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach>"
            + "</script>")
    int reorder(@Param("playlistId") Long playlistId, @Param("songIds") List<Long> songIds);
}
