package com.fantasy.library.service;

import com.fantasy.library.entity.SensitiveHit;
import com.fantasy.library.mapper.SensitiveHitMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 敏感词命中留痕（独立事务）。
 *
 * <p>调用方在拦下内容后会抛业务异常并回滚自己的事务，
 * 留痕必须用 REQUIRES_NEW 独立提交，否则记录会被一起回滚掉。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SensitiveHitRecorder {

    private static final int EXCERPT_LENGTH = 80;

    private final SensitiveHitMapper hitMapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void record(Long userId, String scene, String hitWord, String text) {
        try {
            SensitiveHit entity = new SensitiveHit();
            entity.setUserId(userId);
            entity.setScene(scene);
            entity.setHitWord(hitWord);
            entity.setExcerpt(text == null ? null
                    : (text.length() > EXCERPT_LENGTH ? text.substring(0, EXCERPT_LENGTH) + "…" : text));
            hitMapper.insert(entity);
        } catch (Exception e) {
            log.warn("[敏感词] 命中记录写入失败 userId={} scene={}：{}", userId, scene, e.getMessage());
        }
    }
}
