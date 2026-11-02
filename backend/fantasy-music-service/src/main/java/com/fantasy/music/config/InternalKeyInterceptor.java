package com.fantasy.music.config;

import com.fantasy.common.constant.CommonConstants;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Feign 调用用户服务内部接口时附加 X-Internal-Key（与 library/user-service 一致）。
 * <p>网关会剥离客户端伪造的同名头，因此该密钥只在服务间生效。</p>
 */
@Component
public class InternalKeyInterceptor implements RequestInterceptor {

    @Value("${fantasy.internal.key}")
    private String internalKey;

    @Override
    public void apply(RequestTemplate template) {
        if (internalKey != null && !internalKey.isBlank()) {
            template.header(CommonConstants.HEADER_INTERNAL_KEY, internalKey);
        }
    }
}
