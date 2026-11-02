package com.fantasy.library.service;

import com.fantasy.library.dto.PlayProgressRequest;
import com.fantasy.library.entity.PlayProgress;

/**
 * 播放进度持久化（SVC-03）
 */
public interface PlayProgressService {

    /** 保存/更新指定用户某首歌的播放进度（每用户每歌一条，upsert） */
    void save(Long userId, PlayProgressRequest request);

    /** 最近一次播放的进度（跨歌曲，续播入口用），没有则返回 null */
    PlayProgress latest(Long userId);

    /** 指定歌曲的播放进度（切回同一首歌时恢复），没有则返回 null */
    PlayProgress ofSong(Long userId, Long songId);
}
