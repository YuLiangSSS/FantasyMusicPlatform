package com.fantasy.commonweb.filter;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.security.IdentitySigner;
import com.fantasy.common.security.LocalDevSecrets;
import com.fantasy.common.security.UserContext;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 解析网关透传的用户信息，写入线程上下文。
 *
 * <p>下游服务不重复解析 JWT，但**不能无条件相信请求头**：身份头必须带上网关用
 * {@code fantasy.internal.key} 签出的 HMAC 签名（{@link IdentitySigner}），
 * 否则任何人直连 8081/8083 加一个 {@code X-User-Id: 1} 就能冒充管理员。
 * 签名缺失、过期（±5 分钟）或对不上的请求按匿名处理，日志留痕便于排查直连端口的情况。</p>
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class UserContextFilter extends OncePerRequestFilter {

    private final Environment environment;

    /** 与网关共享的身份签名密钥 */
    @Value("${fantasy.internal.key:}")
    private String internalKey;

    @PostConstruct
    void checkInternalKey() {
        // 非生产环境（例如 IDEA 里直接 Run main 类）允许复用 .tools/dev-internal-key.txt，
        // 否则本地开发就得手工配环境变量；生产环境仍然只认环境变量
        if (!IdentitySigner.isUsable(internalKey) && !environment.acceptsProfiles(Profiles.of("prod"))) {
            String local = LocalDevSecrets.internalKey();
            if (local != null) {
                log.info("[鉴权] 未配置 FANTASY_INTERNAL_KEY，使用 .tools/dev-internal-key.txt 作为本地开发密钥");
                internalKey = local;
            }
        }
        if (!IdentitySigner.isUsable(internalKey)) {
            throw new IllegalStateException("fantasy.internal.key 未配置或仍是随仓库公开的示例值，服务无法校验网关身份头。"
                    + "请注入环境变量 FANTASY_INTERNAL_KEY（>=16 位随机串），"
                    + "或先跑一次 scripts\\start-dev.ps1 生成 .tools/dev-internal-key.txt");
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String userIdHeader = request.getHeader(CommonConstants.HEADER_USER_ID);
        String username = request.getHeader(CommonConstants.HEADER_USERNAME);
        String role = request.getHeader(CommonConstants.HEADER_ROLE);
        String timestamp = request.getHeader(CommonConstants.HEADER_USER_TS);
        String signature = request.getHeader(CommonConstants.HEADER_USER_SIGN);
        try {
            if (StringUtils.hasText(userIdHeader)) {
                Long userId = parseUserId(userIdHeader);
                if (userId != null
                        && IdentitySigner.verify(internalKey, userId, username, role, timestamp, signature)) {
                    UserContext.set(userId, username, role);
                } else {
                    log.warn("[鉴权] 丢弃未通过签名的身份头 uri={} method={}（可能是绕过网关直连业务端口）",
                            request.getRequestURI(), request.getMethod());
                }
            }
            chain.doFilter(request, response);
        } finally {
            UserContext.clear();
        }
    }

    private Long parseUserId(String raw) {
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
