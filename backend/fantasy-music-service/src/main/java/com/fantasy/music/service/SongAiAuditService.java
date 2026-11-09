package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.music.client.AiAuditClient;
import com.fantasy.music.entity.SongAiAudit;
import com.fantasy.music.mapper.SongAiAuditMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 歌曲 AI 审核记录：音乐人提交审核时自动落库，平台（后台）只看记录和结果。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SongAiAuditService {

    private static final int MAX_REASON = 500;
    private static final int MAX_TRANSCRIPT = 8000;

    private final SongAiAuditMapper mapper;

    /** 记录一次自动审核结果 */
    public void record(Long songId, AiAuditClient.Audit audit) {
        if (songId == null || audit == null) {
            return;
        }
        SongAiAudit record = new SongAiAudit();
        record.setSongId(songId);
        record.setLevel(StringUtils.hasText(audit.level()) ? audit.level() : "SKIPPED");
        record.setReason(truncate(audit.reason(), MAX_REASON));
        record.setCategories(truncate(audit.categories(), 255));
        record.setHitWord(truncate(audit.hitWord(), 100));
        record.setTranscript(truncate(audit.transcript(), MAX_TRANSCRIPT));
        record.setSource(truncate(audit.source(), 20));
        record.setModel(truncate(audit.model(), 80));
        record.setLatencyMs(audit.latencyMs());
        try {
            mapper.insert(record);
            log.info("[AI 审核记录] songId={} level={} source={}", songId, record.getLevel(), record.getSource());
        } catch (Exception e) {
            // 记录失败不能影响音乐人提交审核
            log.warn("[AI 审核记录] 写入失败 songId={}：{}", songId, e.getMessage());
        }
    }

    /** 某首歌的 AI 审核历史（新的在前） */
    public List<SongAiAudit> bySong(Long songId) {
        return mapper.selectList(new LambdaQueryWrapper<SongAiAudit>()
                .eq(SongAiAudit::getSongId, songId)
                .orderByDesc(SongAiAudit::getId)
                .last("limit 20"));
    }

    /** 删除歌曲时一并清掉它的 AI 审核记录，避免残留孤儿数据 */
    public void deleteBySong(Long songId) {
        if (songId == null) {
            return;
        }
        mapper.delete(new LambdaQueryWrapper<SongAiAudit>().eq(SongAiAudit::getSongId, songId));
    }

    /** 批量取每首歌最新一条 AI 审核（后台列表用） */
    public Map<Long, SongAiAudit> latestOf(List<Long> songIds) {
        if (songIds == null || songIds.isEmpty()) {
            return Map.of();
        }
        List<SongAiAudit> records = mapper.selectList(new LambdaQueryWrapper<SongAiAudit>()
                .in(SongAiAudit::getSongId, songIds)
                .orderByDesc(SongAiAudit::getId));
        Map<Long, SongAiAudit> latest = new HashMap<>();
        for (SongAiAudit record : records) {
            latest.putIfAbsent(record.getSongId(), record);
        }
        return latest;
    }

    private static String truncate(String value, int max) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
