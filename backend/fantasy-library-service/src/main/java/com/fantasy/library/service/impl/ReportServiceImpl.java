package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.client.UserGateway;
import com.fantasy.library.constant.NotificationConstants;
import com.fantasy.library.dto.ReportCreateRequest;
import com.fantasy.library.dto.ReportHandleRequest;
import com.fantasy.library.dto.ReportVO;
import com.fantasy.library.entity.Comment;
import com.fantasy.library.entity.Notification;
import com.fantasy.library.entity.Report;
import com.fantasy.library.mapper.CommentMapper;
import com.fantasy.library.mapper.NotificationMapper;
import com.fantasy.library.mapper.ReportMapper;
import com.fantasy.library.service.ReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 内容举报实现（SRS SOC-05 / ADM-06）。
 *
 * <p>要点：
 * <ul>
 *   <li>被举报对象的标题与作者在提交时快照，之后对象被删也不影响工单可读；</li>
 *   <li>同一举报人不能对同一对象重复提交待处理工单（幂等友好）；</li>
 *   <li>不能举报自己（自己的评论 / 自己的账号）；</li>
 *   <li>处理结果写站内通知反馈给举报人，并写后台审计日志。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportServiceImpl implements ReportService {

    private static final String TYPE_SONG = "SONG";
    private static final String TYPE_COMMENT = "COMMENT";
    private static final String TYPE_USER = "USER";
    private static final String TYPE_MOMENT = "MOMENT";
    private static final String TYPE_MESSAGE = "MESSAGE";
    private static final Set<String> TARGET_TYPES = Set.of(TYPE_SONG, TYPE_COMMENT, TYPE_USER, TYPE_MOMENT, TYPE_MESSAGE);

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_VERIFYING = "VERIFYING";
    private static final String STATUS_ACCEPTED = "ACCEPTED";
    private static final String STATUS_REJECTED = "REJECTED";
    private static final String STATUS_MERGED = "MERGED";

    private static final Map<String, String> REASON_TEXT = reasonTextMap();
    private static final Map<String, String> STATUS_TEXT = Map.of(
            STATUS_PENDING, "待处理",
            STATUS_VERIFYING, "核实中",
            STATUS_ACCEPTED, "已受理",
            STATUS_REJECTED, "已驳回",
            STATUS_MERGED, "已合并");

    private final ReportMapper reportMapper;
    private final CommentMapper commentMapper;
    private final NotificationMapper notificationMapper;
    private final MusicGateway musicGateway;
    private final UserGateway userGateway;
    private final com.fantasy.library.client.MusicClient musicClient;
    private final com.fantasy.library.client.UserClient userClient;

    private static Map<String, String> reasonTextMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("INFRINGE", "侵权 / 版权问题");
        map.put("PORN", "色情低俗");
        map.put("ABUSE", "辱骂攻击");
        map.put("SPAM", "垃圾广告");
        map.put("ILLEGAL", "违法违规");
        map.put("OTHER", "其他");
        return map;
    }

    @Override
    public ReportVO submit(Long userId, String username, ReportCreateRequest request) {
        String targetType = normalizeType(request.getTargetType());
        String reason = normalizeReason(request.getReason());

        // 举报说明（SRS SOC-05）：10-500 字，便于运营核实
        String detail = StringUtils.hasText(request.getDetail()) ? request.getDetail().trim() : "";
        if (detail.length() < 10) {
            throw new BizException("请填写至少 10 字的举报说明（发生了什么、涉及哪段内容）");
        }
        if (detail.length() > 500) {
            throw new BizException("举报说明最多 500 字");
        }

        // 24 小时内同一用户对同一对象只允许举报一次（SRS SOC-05 去重）
        Long recent = reportMapper.selectCount(new LambdaQueryWrapper<Report>()
                .eq(Report::getReporterId, userId)
                .eq(Report::getTargetType, targetType)
                .eq(Report::getTargetId, request.getTargetId())
                .ge(Report::getCreateTime, LocalDateTime.now().minusHours(24)));
        if (recent != null && recent > 0) {
            throw new BizException("你在 24 小时内已举报过该内容，请等待平台处理");
        }

        Report report = new Report();
        report.setReporterId(userId);
        report.setReporterName(StringUtils.hasText(username) ? username : ("用户" + userId));
        report.setTargetType(targetType);
        report.setTargetId(request.getTargetId());
        report.setReason(reason);
        report.setDetail(detail);
        // 举证材料（SRS SOC-05）：最多 3 张，只保留有效地址
        java.util.List<String> evidence = request.getEvidenceUrls() == null ? java.util.List.of()
                : request.getEvidenceUrls().stream().filter(StringUtils::hasText)
                .map(String::trim).limit(3).toList();
        report.setEvidenceUrls(evidence.isEmpty() ? null : String.join(",", evidence));
        report.setStatus(STATUS_PENDING);
        fillTargetSnapshot(report, userId);

        reportMapper.insert(report);
        log.info("[举报] 用户 {} 举报 {} {}（{}, {}）", userId, targetType, request.getTargetId(),
                reason, report.getTargetTitle());
        return toVO(reportMapper.selectById(report.getId()));
    }

    @Override
    public PageResult<ReportVO> mine(Long userId, int page, int size) {
        Page<Report> p = reportMapper.selectPage(new Page<>(normalizePage(page), normalizeSize(size)),
                new LambdaQueryWrapper<Report>()
                        .eq(Report::getReporterId, userId)
                        .orderByDesc(Report::getId));
        return toPage(p);
    }

    @Override
    public PageResult<ReportVO> adminPage(String status, int page, int size) {
        LambdaQueryWrapper<Report> wrapper = new LambdaQueryWrapper<Report>()
                .eq(StringUtils.hasText(status), Report::getStatus, normalizeStatusQuery(status))
                .orderByAsc(Report::getStatus)
                .orderByDesc(Report::getId);
        Page<Report> p = reportMapper.selectPage(new Page<>(normalizePage(page), normalizeSize(size)), wrapper);
        return toPage(p);
    }

    @Override
    public long pendingCount() {
        Long count = reportMapper.selectCount(new LambdaQueryWrapper<Report>().eq(Report::getStatus, STATUS_PENDING));
        return count == null ? 0 : count;
    }

    @Override
    public ReportVO handle(Long adminId, Long reportId, ReportHandleRequest request) {
        Report report = reportMapper.selectById(reportId);
        if (report == null) {
            throw new BizException("举报工单不存在");
        }
        boolean handled = STATUS_ACCEPTED.equals(report.getStatus())
                || STATUS_REJECTED.equals(report.getStatus())
                || STATUS_MERGED.equals(report.getStatus());
        if (handled) {
            throw new BizException("该举报已处理，无需重复操作");
        }
        String action = StringUtils.hasText(request.getAction())
                ? request.getAction().trim().toUpperCase(Locale.ROOT) : "";

        // 核实中（SRS ADM-06）：只推进状态，不做处置
        if ("VERIFY".equals(action) || STATUS_VERIFYING.equals(action)) {
            if (!STATUS_PENDING.equals(report.getStatus())) {
                throw new BizException("只有待处理的举报可以标记为核实中");
            }
            Report update = new Report();
            update.setId(report.getId());
            update.setStatus(STATUS_VERIFYING);
            update.setHandlerId(adminId);
            update.setHandleNote(StringUtils.hasText(request.getNote()) ? request.getNote().trim() : null);
            reportMapper.updateById(update);
            userGateway.recordAudit("VERIFY_REPORT", "REPORT", report.getId(),
                    "核实中：" + report.getTargetType() + " " + report.getTargetId());
            log.info("[举报] 管理员 {} 将工单 {} 标记为核实中", adminId, report.getId());
            return toVO(reportMapper.selectById(report.getId()));
        }

        // 合并处理（SRS ADM-06）：重复举报并入主工单，不再单独处置
        if ("MERGE".equals(action) || STATUS_MERGED.equals(action)) {
            Long mergeIntoId = request.getMergeIntoId();
            if (mergeIntoId == null) {
                throw new BizException("合并处理需要填写要并入的工单号");
            }
            if (mergeIntoId.equals(report.getId())) {
                throw new BizException("不能把工单并入自己");
            }
            Report master = reportMapper.selectById(mergeIntoId);
            if (master == null) {
                throw new BizException("要并入的工单不存在");
            }
            if (STATUS_MERGED.equals(master.getStatus())) {
                throw new BizException("目标工单本身已被合并，请选择主工单");
            }
            Report update = new Report();
            update.setId(report.getId());
            update.setStatus(STATUS_MERGED);
            update.setMergeIntoId(mergeIntoId);
            update.setHandlerId(adminId);
            update.setHandleNote(StringUtils.hasText(request.getNote())
                    ? request.getNote().trim() : "重复举报，已并入工单 #" + mergeIntoId);
            update.setHandleTime(LocalDateTime.now());
            reportMapper.updateById(update);
            notifyReporter(reportMapper.selectById(report.getId()), adminId);
            userGateway.recordAudit("MERGE_REPORT", "REPORT", report.getId(),
                    "合并到工单 #" + mergeIntoId + "：" + report.getTargetType() + " " + report.getTargetId());
            log.info("[举报] 管理员 {} 将工单 {} 合并到 {}", adminId, report.getId(), mergeIntoId);
            return toVO(reportMapper.selectById(report.getId()));
        }

        String status;
        if ("ACCEPT".equals(action) || STATUS_ACCEPTED.equals(action)) {
            status = STATUS_ACCEPTED;
        } else if ("REJECT".equals(action) || STATUS_REJECTED.equals(action)) {
            status = STATUS_REJECTED;
        } else {
            throw new BizException("处理结果只能是通过、驳回、核实中或合并");
        }

        Report update = new Report();
        update.setId(report.getId());
        update.setStatus(status);
        update.setHandlerId(adminId);
        update.setHandleNote(StringUtils.hasText(request.getNote()) ? request.getNote().trim() : null);
        update.setHandleTime(LocalDateTime.now());
        String punish = normalizePunish(request.getPunishType());
        if (STATUS_ACCEPTED.equals(status) && !"NONE".equals(punish)) {
            applyPunish(report, punish, request);
        }
        reportMapper.updateById(update);

        notifyReporter(reportMapper.selectById(report.getId()), adminId);
        userGateway.recordAudit("HANDLE_REPORT", "REPORT", report.getId(),
                (STATUS_ACCEPTED.equals(status) ? "受理" : "驳回") + "举报：" + report.getTargetType()
                        + " " + report.getTargetId()
                        + ("NONE".equals(punish) ? "" : "，处置：" + punish));
        log.info("[举报] 管理员 {} 处理工单 {} -> {}，处置={}", adminId, report.getId(), status, punish);
        return toVO(reportMapper.selectById(report.getId()));
    }

    /** 处置动作：NONE / FREEZE_USER / FREEZE_SONG */
    private String normalizePunish(String raw) {
        String value = StringUtils.hasText(raw) ? raw.trim().toUpperCase(Locale.ROOT) : "NONE";
        if (!"NONE".equals(value) && !"FREEZE_USER".equals(value) && !"FREEZE_SONG".equals(value)) {
            throw new BizException("处置动作只能是 NONE / FREEZE_USER / FREEZE_SONG");
        }
        return value;
    }

    /** 执行举报处置（联动用户冻结 / 歌曲冻结，SRS ADM-06） */
    private void applyPunish(Report report, String punish, ReportHandleRequest request) {
        String reason = StringUtils.hasText(request.getNote())
                ? request.getNote().trim() : "举报处置：违规内容";
        try {
            if ("FREEZE_USER".equals(punish)) {
                if (report.getTargetUserId() == null) {
                    throw new BizException("该举报未关联被举报用户，无法冻结账号");
                }
                int days = request.getPunishDays() == null ? 7 : request.getPunishDays();
                userClient.internalBan(report.getTargetUserId(), days, reason);
            } else if ("FREEZE_SONG".equals(punish)) {
                if (!TYPE_SONG.equals(report.getTargetType())) {
                    throw new BizException("只有歌曲举报可以冻结歌曲");
                }
                musicClient.freezeSong(report.getTargetId(), reason);
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("[举报处置] 执行失败 reportId={} punish={}：{}", report.getId(), punish, e.getMessage());
            throw new BizException("处置执行失败，请稍后重试");
        }
    }

    // ---------------------------------------------------------------- 私有方法

    /** 提交时快照被举报对象信息；同时拦住「举报自己」 */
    private void fillTargetSnapshot(Report report, Long userId) {
        switch (report.getTargetType()) {
            case TYPE_COMMENT -> {
                Comment comment = commentMapper.selectById(report.getTargetId());
                if (comment == null) {
                    throw new BizException("评论不存在或已被删除");
                }
                if (userId.equals(comment.getUserId())) {
                    throw new BizException("不能举报自己的评论");
                }
                report.setTargetUserId(comment.getUserId());
                report.setTargetTitle("评论：" + excerpt(comment.getContent()));
            }
            case TYPE_SONG -> {
                SongVO song;
                try {
                    song = musicGateway.song(report.getTargetId());
                } catch (Exception e) {
                    log.warn("[举报] 查询歌曲失败 songId={}：{}", report.getTargetId(), e.getMessage());
                    song = null;
                }
                if (song == null) {
                    throw new BizException("歌曲不存在或已下架");
                }
                report.setTargetTitle(song.getTitle());
            }
            case TYPE_USER -> {
                if (userId.equals(report.getTargetId())) {
                    throw new BizException("不能举报自己的账号");
                }
                report.setTargetUserId(report.getTargetId());
                report.setTargetTitle("用户 " + report.getTargetId());
            }
            case TYPE_MOMENT -> report.setTargetTitle("动态 " + report.getTargetId());
            case TYPE_MESSAGE -> report.setTargetTitle("私信 " + report.getTargetId());
            default -> throw new BizException("不支持的举报对象类型");
        }
    }

    /** 处理完后给举报人发站内通知 */
    private void notifyReporter(Report report, Long adminId) {
        try {
            Notification n = new Notification();
            n.setReceiverId(report.getReporterId());
            n.setSenderId(adminId);
            n.setReceiverRole(NotificationConstants.ROLE_USER);
            n.setType(NotificationConstants.TYPE_REPORT);
            n.setCategory(NotificationConstants.CATEGORY_SYSTEM);
            n.setTitle("举报处理结果");
            String target = StringUtils.hasText(report.getTargetTitle()) ? report.getTargetTitle() : ("#" + report.getTargetId());
            String result;
            if (STATUS_ACCEPTED.equals(report.getStatus())) {
                result = "已受理，我们会按平台规则处理该内容";
            } else if (STATUS_MERGED.equals(report.getStatus())) {
                result = "与你举报内容相同的工单已受理，已并入工单 #"
                        + (report.getMergeIntoId() == null ? "" : report.getMergeIntoId()) + " 统一处理";
            } else {
                result = "经核实暂不处理";
            }
            String note = StringUtils.hasText(report.getHandleNote()) ? "（说明：" + report.getHandleNote() + "）" : "";
            n.setContent("你举报的「" + target + "」" + result + note);
            n.setBizId(report.getId());
            n.setIsRead(false);
            notificationMapper.insert(n);
        } catch (Exception e) {
            log.warn("[举报] 结果通知发送失败 reportId={}：{}", report.getId(), e.getMessage());
        }
    }

    private PageResult<ReportVO> toPage(Page<Report> p) {
        List<ReportVO> records = p.getRecords().stream().map(this::toVO).toList();
        return PageResult.of(records, p.getTotal(), p.getCurrent(), p.getSize());
    }

    private ReportVO toVO(Report report) {
        ReportVO vo = new ReportVO();
        vo.setId(report.getId());
        vo.setReporterId(report.getReporterId());
        vo.setReporterName(report.getReporterName());
        vo.setTargetType(report.getTargetType());
        vo.setTargetId(report.getTargetId());
        vo.setTargetTitle(report.getTargetTitle());
        vo.setTargetUserId(report.getTargetUserId());
        vo.setReason(report.getReason());
        vo.setReasonText(REASON_TEXT.getOrDefault(report.getReason(), report.getReason()));
        vo.setDetail(report.getDetail());
        vo.setEvidenceUrls(StringUtils.hasText(report.getEvidenceUrls())
                ? java.util.Arrays.stream(report.getEvidenceUrls().split(","))
                .map(String::trim).filter(StringUtils::hasText).toList()
                : java.util.List.of());
        vo.setStatus(report.getStatus());
        vo.setStatusText(STATUS_TEXT.getOrDefault(report.getStatus(), report.getStatus()));
        vo.setHandlerId(report.getHandlerId());
        vo.setHandleNote(report.getHandleNote());
        vo.setHandleTime(report.getHandleTime());
        vo.setMergeIntoId(report.getMergeIntoId());
        vo.setCreateTime(report.getCreateTime());
        return vo;
    }

    private String normalizeType(String targetType) {
        String type = StringUtils.hasText(targetType) ? targetType.trim().toUpperCase(Locale.ROOT) : "";
        if (!TARGET_TYPES.contains(type)) {
            throw new BizException("不支持的举报对象类型");
        }
        return type;
    }

    private String normalizeReason(String reason) {
        String value = StringUtils.hasText(reason) ? reason.trim().toUpperCase(Locale.ROOT) : "";
        if (!REASON_TEXT.containsKey(value)) {
            throw new BizException("不支持的举报原因");
        }
        return value;
    }

    private String normalizeStatusQuery(String status) {
        if (!StringUtils.hasText(status)) {
            return null;
        }
        String value = status.trim().toUpperCase(Locale.ROOT);
        return STATUS_TEXT.containsKey(value) ? value : null;
    }

    private int normalizePage(int page) {
        return Math.max(page, 1);
    }

    private int normalizeSize(int size) {
        return Math.min(Math.max(size, 1), 50);
    }

    private String excerpt(String content) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        String text = content.trim();
        return text.length() <= 30 ? text : text.substring(0, 30) + "…";
    }
}
