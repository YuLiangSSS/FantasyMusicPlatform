package com.fantasy.music.service;

import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.music.dto.AlbumDetail;
import com.fantasy.music.dto.ArtistDetail;
import com.fantasy.music.dto.HomeResponse;
import com.fantasy.music.dto.SearchResult;

import java.util.List;

public interface MusicService {

    HomeResponse home();

    PageResult<SongVO> songs(String genre, int page, int size);

    SongVO song(Long id);

    List<SongVO> songsByIds(List<Long> ids);

    List<SongVO> hotSongs(int limit);

    List<SongVO> newSongs(int limit);

    List<SongVO> relatedSongs(Long id, int limit);

    SearchResult search(String keyword, String type, int page, int size);

    List<String> hotKeywords();

    List<String> suggest(String keyword);

    List<ArtistVO> artists(int page, int size, String genre);

    ArtistDetail artistDetail(Long id);

    AlbumDetail albumDetail(Long id);

    String lyric(Long id);

    long recordPlay(Long id);
}
