package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.dto.PayoutAccountRequest;
import com.fantasy.user.dto.PayoutAccountVO;
import com.fantasy.user.entity.UserThirdAccount;
import com.fantasy.user.mapper.UserThirdAccountMapper;
import com.fantasy.user.service.PayoutAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 第三方收款账户绑定：绑定 / 脱敏展示 / 解绑。
 */
@Service
@RequiredArgsConstructor
public class PayoutAccountServiceImpl implements PayoutAccountService {

    /** 每个用户最多绑定的收款账户数 */
    private static final int MAX_ACCOUNTS = 5;

    private final UserThirdAccountMapper accountMapper;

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
            vo.setMaskedAccountNo(mask(account.getAccountNo()));
            vo.setIsDefault(Boolean.TRUE.equals(account.getIsDefault()));
            vo.setCreateTime(account.getCreateTime());
            vos.add(vo);
        }
        return vos;
    }

    @Override
    public void bind(Long userId, PayoutAccountRequest request) {
        Long count = accountMapper.selectCount(new LambdaQueryWrapper<UserThirdAccount>()
                .eq(UserThirdAccount::getUserId, userId));
        if (count != null && count >= MAX_ACCOUNTS) {
            throw new BizException(400, "最多绑定 " + MAX_ACCOUNTS + " 个收款账户");
        }
        String channel = request.getChannel().trim().toUpperCase();
        String accountNo = request.getAccountNo().trim();
        Long dup = accountMapper.selectCount(new LambdaQueryWrapper<UserThirdAccount>()
                .eq(UserThirdAccount::getUserId, userId)
                .eq(UserThirdAccount::getChannel, channel)
                .eq(UserThirdAccount::getAccountNo, accountNo));
        if (dup != null && dup > 0) {
            throw new BizException(400, "该收款账户已绑定");
        }
        UserThirdAccount account = new UserThirdAccount();
        account.setUserId(userId);
        account.setChannel(channel);
        account.setAccountName(request.getAccountName().trim());
        account.setAccountNo(accountNo);
        account.setBankName(StringUtils.hasText(request.getBankName())
                ? request.getBankName().trim() : null);
        // 第一个绑定的账户自动设为默认打款账户
        account.setIsDefault(count == null || count == 0);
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
            // 顺延最早的账户为默认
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
