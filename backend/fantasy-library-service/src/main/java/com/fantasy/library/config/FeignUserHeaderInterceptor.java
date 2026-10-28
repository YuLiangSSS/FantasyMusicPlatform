package com.fantasy.library.config;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.security.UserContext;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Feign 调用透传当前用户身份（X-User-Id / X-Username / X-User-Role），
 * 使下游服务（如用户服务的管理员校验）能拿到与网关一致的 UserContext。
 */
@Component
public class FeignUserHeaderInterceptor implements RequestInterceptor {

    @Override
    public void apply(RequestTemplate template) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return;
        }
        template.header(CommonConstants.HEADER_USER_ID, String.valueOf(userId));
        if (StringUtils.hasText(UserContext.getUsername())) {
            template.header(CommonConstants.HEADER_USERNAME, UserContext.getUsername());
        }
        if (StringUtils.hasText(UserContext.getRole())) {
            template.header(CommonConstants.HEADER_ROLE, UserContext.getRole());
        }
    }
}
