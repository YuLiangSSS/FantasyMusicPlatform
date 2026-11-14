package com.fantasy.user.service;

import com.fantasy.common.result.PageResult;
import com.fantasy.user.dto.AppealCreateRequest;
import com.fantasy.user.dto.AppealHandleRequest;
import com.fantasy.user.dto.AppealVO;
import com.fantasy.user.dto.BanInfoVO;
import com.fantasy.user.dto.BanRequest;
import org.springframework.web.multipart.MultipartFile;

/**
 * 封禁申诉服务
 */
public interface AppealService {

    /** 当前账号的封禁信息（申诉页展示） */
    BanInfoVO banInfo(Long userId);

    /** 上传申诉凭证图片，返回访问URL */
    String uploadEvidence(Long userId, MultipartFile file);

    /** 提交申诉（仅封禁用户可提交，且不能存在待处理申诉） */
    AppealVO submitAppeal(Long userId, AppealCreateRequest request);

    /** 我的申诉记录列表（按时间倒序） */
    java.util.List<AppealVO> myAppeals(Long userId);

    /** 管理员分页查看申诉（status 可选过滤） */
    PageResult<AppealVO> adminPage(String status, Integer page, Integer size);

    /** 待处理申诉数量（管理员待办徽标） */
    long pendingCount();

    /** 处理申诉：通过则解封，驳回则附驳回理由 */
    AppealVO handle(Long appealId, Long handlerId, AppealHandleRequest request);

    /** 封禁用户（days=0 或 null 表示永久） */
    void ban(Long userId, BanRequest request);

    /** 解封用户（清空封禁状态、移除 Redis 封禁缓存） */
    void unban(Long userId);

    /** 某用户的封禁 / 解封记录（后台查询历史，按时间倒序） */
    java.util.List<com.fantasy.user.entity.UserBanRecord> banRecords(Long userId);
}
