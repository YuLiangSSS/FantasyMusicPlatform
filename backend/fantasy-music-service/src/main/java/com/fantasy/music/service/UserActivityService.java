package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.music.dto.UserActivityFeed;
import com.fantasy.music.entity.Moment;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.MomentMapper;
import com.fantasy.music.mapper.MusicSongMapper;
import com.fantasy.music.mapper.SingerInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;

/**
 * 用户主页动态聚合（用户主页页面使用）。
 *
 * <p>数据来源都在曲库服务：音乐人资料（cre_singer_info）、已发布作品（music_song）、
 * 歌手动态（t_moment）。用户注册、乐评等事件分别由用户服务、曲库服务之外的服务提供，
 * 前端合并成一条时间轴。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserActivityService {

    /** 每类动态最多返回条数 */
    private static final int MAX_ITEMS = 20;

    private static final String SONG_PUBLISHED = "PUBLISHED";
    private static final String MOMENT_PUBLISHED = "PUBLISHED";

    private final SingerInfoMapper singerInfoMapper;
    private final MusicSongMapper songMapper;
    private final MomentMapper momentMapper;

    /** 用户主页动态：音乐人资料 + 已发布作品 + 歌手动态 */
    public UserActivityFeed feed(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BizException(400, "用户ID无效");
        }
        UserActivityFeed feed = new UserActivityFeed();
        SingerInfo singer = findSinger(userId);
        if (singer == null) {
            return feed;
        }
        UserActivityFeed.SingerCard card = toSingerCard(singer);
        // 作品数以「已发布」实际条数为准，避免 cre_singer_info.song_count 快照过期
        card.setSongCount(Math.toIntExact(songMapper.selectCount(new LambdaQueryWrapper<MusicSong>()
                .eq(MusicSong::getArtistId, singer.getId())
                .eq(MusicSong::getPublishStatus, SONG_PUBLISHED))));
        feed.setSinger(card);
        feed.setSongs(publishedSongs(singer.getId()));
        feed.setMoments(publishedMoments(userId));
        return feed;
    }

    /** 用户对应的音乐人资料（普通用户返回 null） */
    private SingerInfo findSinger(Long userId) {
        return singerInfoMapper.selectOne(new LambdaQueryWrapper<SingerInfo>()
                .eq(SingerInfo::getUserId, userId)
                .orderByAsc(SingerInfo::getId)
                .last("limit 1"));
    }

    /** 已发布作品：草稿 / 审核中 / 已下架都不展示 */
    private List<UserActivityFeed.SongItem> publishedSongs(Long singerId) {
        List<MusicSong> songs = songMapper.selectList(new LambdaQueryWrapper<MusicSong>()
                .eq(MusicSong::getArtistId, singerId)
                .eq(MusicSong::getPublishStatus, SONG_PUBLISHED)
                .orderByDesc(MusicSong::getId)
                .last("limit " + MAX_ITEMS));
        return songs.stream().map(song -> {
            UserActivityFeed.SongItem item = new UserActivityFeed.SongItem();
            item.setId(song.getId());
            item.setTitle(song.getTitle());
            item.setAlbumName(song.getAlbumName());
            item.setCoverUrl(song.getCoverUrl());
            item.setGenre(song.getGenre());
            item.setDuration(song.getDuration());
            item.setPlayCount(song.getPlayCount() == null ? 0L : song.getPlayCount());
            item.setSongLevel(song.getSongLevel() == null ? 0 : song.getSongLevel());
            item.setReleaseDate(song.getReleaseDate() == null ? null : song.getReleaseDate().toString());
            item.setCreateTime(song.getCreateTime());
            return item;
        }).toList();
    }

    /** 歌手动态（只展示已发布） */
    private List<UserActivityFeed.MomentItem> publishedMoments(Long userId) {
        List<Moment> moments = momentMapper.selectList(new LambdaQueryWrapper<Moment>()
                .eq(Moment::getUserId, userId)
                .eq(Moment::getStatus, MOMENT_PUBLISHED)
                .orderByDesc(Moment::getId)
                .last("limit " + MAX_ITEMS));
        return moments.stream().map(moment -> {
            UserActivityFeed.MomentItem item = new UserActivityFeed.MomentItem();
            item.setId(moment.getId());
            item.setContent(moment.getContent());
            item.setImages(splitImages(moment.getImages()));
            item.setSongId(moment.getSongId());
            item.setSongTitle(moment.getSongTitle());
            item.setSingerName(moment.getSingerName());
            item.setCreateTime(moment.getCreateTime());
            return item;
        }).toList();
    }

    private List<String> splitImages(String images) {
        if (!StringUtils.hasText(images)) {
            return List.of();
        }
        return Arrays.stream(images.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }

    private UserActivityFeed.SingerCard toSingerCard(SingerInfo singer) {
        UserActivityFeed.SingerCard card = new UserActivityFeed.SingerCard();
        card.setId(singer.getId());
        card.setName(singer.getName());
        card.setAvatarUrl(singer.getAvatarUrl());
        card.setCoverUrl(singer.getCoverUrl());
        card.setBio(singer.getBio());
        card.setGenre(singer.getGenre());
        card.setRegion(singer.getRegion());
        card.setSongCount(singer.getSongCount() == null ? 0 : singer.getSongCount());
        card.setAlbumCount(singer.getAlbumCount() == null ? 0 : singer.getAlbumCount());
        card.setFollowerCount(singer.getFollowerCount() == null ? 0L : singer.getFollowerCount());
        card.setCreateTime(singer.getCreateTime());
        return card;
    }
}
