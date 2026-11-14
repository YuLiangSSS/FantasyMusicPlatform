package com.fantasy.library.service;

import com.fantasy.library.dto.DownloadItemVO;

import java.util.List;

/**
 * 歌曲下载记录与离线有效期管理（SVC-03）
 */
public interface DownloadService {

    /** 记录一次下载：新记录写入有效期，已有记录刷新有效期；VIP 专属歌曲仅 VIP 可下载 */
    void download(Long userId, Long songId, String quality);

    /** 我的下载列表（含歌曲信息、过期状态与剩余天数） */
    List<DownloadItemVO> list(Long userId);

    /** 删除下载记录 */
    void remove(Long userId, Long songId);
}
