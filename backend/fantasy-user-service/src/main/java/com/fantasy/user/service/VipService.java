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

    /**
     * 发起支付。
     *
     * @param method MOCK（默认，演示用）/ ALIPAY（支付宝沙箱，返回 payUrl）/ WXPAY（需商户号，未配置会报错）
     */
    VipPayResultVO payOrder(Long userId, Long orderId, String method);

    /**
     * 支付宝异步回调：验签通过后把订单置为已支付并延长 VIP（幂等，重复回调返回 true）。
     *
     * @return true 表示可以给支付宝回 success
     */
    boolean markPaidByAlipay(String orderNo, String tradeNo, java.math.BigDecimal amount);

    /** 取消未支付的订单（仅本人、仅 PENDING） */
    com.fantasy.user.dto.VipOrderVO cancelOrder(Long userId, Long orderId);

    /** 最近 VIP 订单（按创建时间倒序，最多 20 条） */
    List<VipOrderVO> recentOrders(Long userId, Integer limit);

    /** 内测模拟续费（仅 role=TESTER），免费增加会员天数 */
    VipStatusVO testerRenew(Long userId, Integer days);

    /** 内测模拟过期（仅 role=TESTER），把到期时间改成 1 分钟前 */
    VipStatusVO testerExpire(Long userId);
}
