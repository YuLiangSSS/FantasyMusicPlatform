package com.fantasy.library.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.library.entity.RecRecommendRecord;
import com.fantasy.library.mapper.RecRecommendRecordMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 推荐效果回写（SVC-10「推荐效果回写」）。
 *
 * <p>原来只有「猜你喜欢」的召回与排序，没有任何曝光/点击记录，无法评估推荐效果。
 * 现在：前端展示一批就调 {@link #expose} 落曝光记录（带 batchId + 位置），
 * 用户点击/播放就调 {@link #click} 标记，管理端可以用 {@link #stats} 看 CTR。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendFeedbackService {

    private final RecRecommendRecordMapper recordMapper;

    /** 批量曝光上报；返回批次号供后续点击回写使用 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> expose(Long userId, List<Long> songIds, String scene) {
        String batchId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String safeScene = scene == null || scene.isBlank() ? "GUESS" : scene.trim().toUpperCase();
        int position = 0;
        int inserted = 0;
        for (Long songId : new LinkedHashSet<>(songIds == null ? List.<Long>of() : songIds)) {
            if (songId == null) {
                continue;
            }
            RecRecommendRecord record = new RecRecommendRecord();
            record.setUserId(userId);
            record.setSongId(songId);
            record.setScene(safeScene);
            record.setBatchId(batchId);
            record.setPosition(position++);
            record.setClicked(false);
            record.setPlayed(false);
            recordMapper.insert(record);
            inserted++;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("batchId", batchId);
        result.put("count", inserted);
        return result;
    }

    /** 点击/播放回写：优先标记本批次里该歌的曝光记录，没有曝光记录时补一条 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> click(Long userId, Long songId, String scene, String batchId) {
        String safeScene = scene == null || scene.isBlank() ? "GUESS" : scene.trim().toUpperCase();
        LambdaQueryWrapper<RecRecommendRecord> wrapper = new LambdaQueryWrapper<RecRecommendRecord>()
                .eq(RecRecommendRecord::getUserId, userId)
                .eq(RecRecommendRecord::getSongId, songId)
                .eq(RecRecommendRecord::getScene, safeScene)
                .eq(RecRecommendRecord::getClicked, false)
                .orderByDesc(RecRecommendRecord::getId)
                .last("limit 1");
        if (batchId != null && !batchId.isBlank()) {
            wrapper.eq(RecRecommendRecord::getBatchId, batchId.trim());
        }
        RecRecommendRecord record = recordMapper.selectOne(wrapper);
        if (record == null) {
            record = new RecRecommendRecord();
            record.setUserId(userId);
            record.setSongId(songId);
            record.setScene(safeScene);
            record.setBatchId(batchId);
            // position = -1：这条不是真实曝光（用户没走推荐），统计时不计入曝光/CTR
            record.setPosition(-1);
            record.setClicked(true);
            record.setPlayed(true);
            record.setClickTime(LocalDateTime.now());
            recordMapper.insert(record);
        } else {
            record.setClicked(true);
            record.setPlayed(true);
            record.setClickTime(LocalDateTime.now());
            recordMapper.updateById(record);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("songId", songId);
        result.put("clicked", true);
        result.put("batchId", record.getBatchId());
        return result;
    }

    /** 推荐效果统计（默认近 7 天）：整体曝光/点击/CTR + 推荐外直点 + 单曲明细 */
    public Map<String, Object> stats(int days) {
        int safeDays = Math.max(1, Math.min(days, 90));
        LocalDateTime since = LocalDate.now().minusDays(safeDays - 1L).atStartOfDay();
        long exposure = recordMapper.countSince(since);
        long clicks = recordMapper.clickedSince(since);
        long directClicks = recordMapper.directClickSince(since);
        double ctr = exposure == 0 ? 0D : Math.round(clicks * 10000.0 / exposure) / 100.0;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", safeDays);
        result.put("exposure", exposure);
        result.put("clicks", clicks);
        result.put("ctr", ctr);
        result.put("directClicks", directClicks);
        result.put("songs", recordMapper.statsBySong(since, 50));
        return result;
    }
}
