package com.fantasy.user.service;

import com.fantasy.user.dto.VipOrderCreateRequest;
import com.fantasy.user.dto.VipOrderVO;
import com.fantasy.user.dto.VipPayResultVO;
import com.fantasy.user.dto.VipPlanVO;
import com.fantasy.user.dto.VipStatusVO;

import java.util.List;

/**
 * VIP 会员与模拟支付服务
 */
public interface VipService {

    /** 会员套餐列表（服务端静态配置） */
    List<VipPlanVO> listPlans();

    /** 当前用户 VIP 状态 */
    VipStatusVO status(Long userId);

    /** 创建 VIP 订单（初始状态 PENDING） */
    VipOrderVO createOrder(Long userId, VipOrderCreateRequest request);

    /** 模拟支付订单，支付成功后延长会员有效期 */
    VipPayResultVO payOrder(Long userId, Long orderId);

    /** 最近 VIP 订单（按创建时间倒序，最多 20 条） */
    List<VipOrderVO> recentOrders(Long userId, Integer limit);

    /** 内测模拟续费（仅 role=TESTER），免费增加会员天数 */
    VipStatusVO testerRenew(Long userId, Integer days);

    /** 内测模拟过期（仅 role=TESTER），把到期时间改成 1 分钟前 */
    VipStatusVO testerExpire(Long userId);
}
