package com.fantasy.library.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.security.SensitiveWords;
import com.fantasy.library.entity.SensitiveHit;
import com.fantasy.library.entity.SensitiveWord;
import com.fantasy.library.mapper.SensitiveHitMapper;
import com.fantasy.library.mapper.SensitiveWordMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 敏感词过滤（SRS BR-08）。
 *
 * <p>词库来自 {@code t_sensitive_word}，进程内缓存 60 秒（管理端增删后立即使缓存失效）；
 * 评论、私信、动态、昵称/简介在写入前统一调用 {@link #check}，
 * 命中即拒绝并写入 {@code t_sensitive_hit} 留痕，供后台复核。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SensitiveWordService {

    private static final long CACHE_TTL_MILLIS = 60_000L;
    private static final int EXCERPT_LENGTH = 80;

    private final SensitiveWordMapper wordMapper;
    private final SensitiveHitMapper hitMapper;
    private final SensitiveHitRecorder hitRecorder;

    private volatile List<String> cache = List.of();
    private volatile long cachedAt = 0L;

    /** 校验文本：命中敏感词则抛业务异常并留痕；未命中直接返回 */
    public void check(Long userId, String scene, String text) {
        if (!StringUtils.hasText(text)) {
            return;
        }
        String hit = SensitiveWords.firstHit(text, words());
        if (hit == null) {
            return;
        }
        hitRecorder.record(userId, scene, hit, text);
        log.warn("[敏感词] 拦截 userId={} scene={} word={}", userId, scene, hit);
        throw new BizException("内容包含敏感词「" + hit + "」，请修改后再提交");
    }

    /** 内部接口用：只返回判定结果，不抛异常 */
    public Map<String, Object> inspect(Long userId, String scene, String text) {
        String hit = SensitiveWords.firstHit(text, words());
        if (hit != null && userId != null) {
            hitRecorder.record(userId, scene, hit, text);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pass", hit == null);
        result.put("hitWord", hit);
        return result;
    }

    // ---------------------------------------------------------------- 词库管理

    public List<SensitiveWord> listWords() {
        return wordMapper.selectList(new LambdaQueryWrapper<SensitiveWord>().orderByDesc(SensitiveWord::getId));
    }

    @Transactional(rollbackFor = Exception.class)
    public SensitiveWord addWord(Long adminId, String word) {
        if (!StringUtils.hasText(word)) {
            throw new BizException("敏感词不能为空");
        }
        String value = word.trim();
        if (value.length() > 40) {
            throw new BizException("敏感词最多 40 个字符");
        }
        Long exists = wordMapper.selectCount(new LambdaQueryWrapper<SensitiveWord>().eq(SensitiveWord::getWord, value));
        if (exists != null && exists > 0) {
            throw new BizException("该敏感词已存在");
        }
        SensitiveWord entity = new SensitiveWord();
        entity.setWord(value);
        entity.setEnabled(true);
        entity.setCreateBy(adminId);
        wordMapper.insert(entity);
        invalidate();
        return wordMapper.selectById(entity.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeWord(Long id) {
        SensitiveWord word = wordMapper.selectById(id);
        if (word == null) {
            throw new BizException("敏感词不存在");
        }
        wordMapper.deleteById(id);
        invalidate();
    }

    /** 命中记录（后台复核） */
    public PageResult<SensitiveHit> listHits(int page, int size) {
        Page<SensitiveHit> p = hitMapper.selectPage(new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 50)),
                new LambdaQueryWrapper<SensitiveHit>().orderByDesc(SensitiveHit::getId));
        return PageResult.of(p.getRecords(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    // ---------------------------------------------------------------- 内部

        private List<String> words() {
        long now = System.currentTimeMillis();
        if (now - cachedAt < CACHE_TTL_MILLIS && !cache.isEmpty()) {
            return cache;
        }
        try {
            List<SensitiveWord> rows = wordMapper.selectList(new LambdaQueryWrapper<SensitiveWord>()
                    .eq(SensitiveWord::getEnabled, true));
            List<String> list = new ArrayList<>();
            for (SensitiveWord row : rows) {
                if (StringUtils.hasText(row.getWord())) {
                    list.add(row.getWord());
                }
            }
            cache = list;
            cachedAt = now;
        } catch (Exception e) {
            log.warn("[敏感词] 词库加载失败，沿用上次缓存：{}", e.getMessage());
        }
        return cache;
    }

    private void invalidate() {
        cachedAt = 0L;
    }
}
