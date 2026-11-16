package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.dto.PayoutAccountRequest;
import com.fantasy.user.dto.PayoutAccountVO;
import com.fantasy.user.entity.User;
import com.fantasy.user.entity.UserThirdAccount;
import com.fantasy.user.mapper.UserMapper;
import com.fantasy.user.mapper.UserThirdAccountMapper;
import com.fantasy.user.service.CryptoService;
import com.fantasy.user.service.PayoutAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 第三方收款账户绑定：绑定 / 脱敏展示 / 解绑。
 *
 * <p>SRS ACC-05：收款人须已完成实名且姓名与实名一致；账号 AES 加密入库；
 * 每个渠道只允许绑定 1 个账户（支付宝 / 微信 / 银行卡 各一）。</p>
 */
@Service
@RequiredArgsConstructor
public class PayoutAccountServiceImpl implements PayoutAccountService {

    private final UserThirdAccountMapper accountMapper;
    private final UserMapper userMapper;
    private final CryptoService cryptoService;

    @Override
    public List<PayoutAccountVO> list(Long userId) {
        List<UserThirdAccount> accounts = accountMapper.selectList(
                new LambdaQueryWrapper<UserThirdAccount>()
                        .eq(UserThirdAccount::getUserId, userId)
                        .orderByDesc(UserThirdAccount::getIsDefault)
                        .orderByAsc(UserThirdAccount::getId));
        List<PayoutAccountVO> vos = new ArrayList<>();
        for (UserThirdAccount account : accounts) {
            PayoutAccountVO vo = new PayoutAccountVO();
            vo.setId(account.getId());
            vo.setChannel(account.getChannel());
            vo.setBankName(account.getBankName());
            vo.setAccountName(account.getAccountName());
            vo.setMaskedAccountNo(mask(cryptoService.decrypt(account.getAccountNo())));
            vo.setIsDefault(Boolean.TRUE.equals(account.getIsDefault()));
            vo.setCreateTime(account.getCreateTime());
            vos.add(vo);
        }
        return vos;
    }

    @Override
    public void bind(Long userId, PayoutAccountRequest request) {
        // ACC-05：必须已完成实名认证
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(com.fantasy.common.result.ErrorCode.USER_NOT_FOUND);
        }
        if (!StringUtils.hasText(user.getRealName())) {
            throw new BizException("请先完成实名认证后再绑定收款账户");
        }
        String accountName = request.getAccountName().trim();
        // 收款人姓名必须与实名一致
        if (!accountName.equals(user.getRealName().trim())) {
            throw new BizException("收款人姓名必须与实名认证姓名一致");
        }

        String channel = request.getChannel().trim().toUpperCase();
        // 每个渠道仅允许绑定 1 个账户
        Long channelCount = accountMapper.selectCount(new LambdaQueryWrapper<UserThirdAccount>()
                .eq(UserThirdAccount::getUserId, userId)
                .eq(UserThirdAccount::getChannel, channel));
        if (channelCount != null && channelCount > 0) {
            throw new BizException("该渠道已绑定收款账户，请先解绑后再绑定");
        }

        String accountNo = request.getAccountNo().trim();
        Long total = accountMapper.selectCount(new LambdaQueryWrapper<UserThirdAccount>()
                .eq(UserThirdAccount::getUserId, userId));

        UserThirdAccount account = new UserThirdAccount();
        account.setUserId(userId);
        account.setChannel(channel);
        account.setAccountName(accountName);
        // 账号 AES 加密入库 + 摘要用于去重
        account.setAccountNo(cryptoService.encrypt(accountNo));
        account.setAccountNoHash(cryptoService.sha256(accountNo));
        account.setBankName(StringUtils.hasText(request.getBankName())
                ? request.getBankName().trim() : null);
        account.setIsDefault(total == null || total == 0);
        accountMapper.insert(account);
    }

    @Override
    public void remove(Long userId, Long id) {
        UserThirdAccount account = accountMapper.selectById(id);
        if (account == null || !userId.equals(account.getUserId())) {
            throw new BizException(404, "收款账户不存在");
        }
        accountMapper.deleteById(id);
        if (Boolean.TRUE.equals(account.getIsDefault())) {
            UserThirdAccount next = accountMapper.selectOne(new LambdaQueryWrapper<UserThirdAccount>()
                    .eq(UserThirdAccount::getUserId, userId)
                    .orderByAsc(UserThirdAccount::getId)
                    .last("limit 1"));
            if (next != null) {
                accountMapper.update(null, new LambdaUpdateWrapper<UserThirdAccount>()
                        .eq(UserThirdAccount::getId, next.getId())
                        .set(UserThirdAccount::getIsDefault, true));
            }
        }
    }

    /** 账号脱敏：保留前 3 后 4（邮箱保留首字符 + 域名） */
    private static String mask(String accountNo) {
        if (accountNo == null || accountNo.isBlank()) {
            return "";
        }
        int at = accountNo.indexOf('@');
        if (at > 0) {
            String name = accountNo.substring(0, at);
            String domain = accountNo.substring(at);
            String head = name.substring(0, Math.min(2, name.length()));
            return head + "***" + domain;
        }
        if (accountNo.length() <= 7) {
            return accountNo.charAt(0) + "****";
        }
        return accountNo.substring(0, 3) + "****" + accountNo.substring(accountNo.length() - 4);
    }
}
