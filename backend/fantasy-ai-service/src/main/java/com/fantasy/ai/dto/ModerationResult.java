package com.fantasy.ai.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 内容安全判定结果。
 *
 * <p>level：SAFE 正常 / SUSPECT 需人工复核 / VIOLATION 明确违规 / SKIPPED AI 未参与（放行）。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModerationResult {

    private String level;

    private List<String> categories;

    private String reason;

    private String model;

    private long modelLatencyMs;

    /** 是否命中缓存 */
    private boolean cached;

    private long totalLatencyMs;

    /** AI 不可用时一律放行，业务侧不需要做任何处理 */
    public static ModerationResult skipped(String reason, long start) {
        return new ModerationResult("SKIPPED", List.of(), reason, null, 0, false,
                System.currentTimeMillis() - start);
    }

    public ModerationResult withLatency(long latency) {
        this.totalLatencyMs = latency;
        return this;
    }

    public boolean violation() {
        return "VIOLATION".equals(level);
    }
}
