package com.fantasy.user.service;

import com.fantasy.user.dto.PayoutAccountRequest;
import com.fantasy.user.dto.PayoutAccountVO;
import com.fantasy.user.entity.UserThirdAccount;

import java.util.List;

/**
 * 第三方收款账户绑定（SVC-01）：支付宝 / 微信收款账户的绑定与管理
 */
public interface PayoutAccountService {

    /** 我的收款账户列表（账号脱敏展示） */
    List<PayoutAccountVO> list(Long userId);

    /** 绑定收款账户（最多 5 个；重复账号报错；首个自动设为默认） */
    void bind(Long userId, PayoutAccountRequest request);

    /** 解绑收款账户（仅能删自己的；删除默认账户时自动顺延） */
    void remove(Long userId, Long id);
}
