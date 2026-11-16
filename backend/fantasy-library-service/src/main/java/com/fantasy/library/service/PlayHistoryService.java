package com.fantasy.library.service;

import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.library.dto.PlayHistoryItemVO;
import com.fantasy.library.dto.PlayHistoryRequest;

import java.util.List;

public interface PlayHistoryService {

    void record(Long userId, PlayHistoryRequest request);

    List<SongVO> recent(Long userId, int limit);

    /** 分页查询播放历史（SRS PLAY-06）：可按时间范围、是否听完筛选 */
    PageResult<PlayHistoryItemVO> page(Long userId, int page, int size, String fromDate, String toDate, Boolean completed);

    /** 删除单条播放记录（SRS PLAY-06） */
    void delete(Long userId, Long recordId);

    /** 清空全部播放历史（SRS PLAY-06），返回删除条数 */
    int clear(Long userId);
}
