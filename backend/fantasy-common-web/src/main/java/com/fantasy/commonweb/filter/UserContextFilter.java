package com.fantasy.commonweb.filter;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.security.UserContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 解析网关透传的用户信息，写入线程上下文。
 * <p>下游服务不重复解析 JWT，鉴权统一由网关负责。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class UserContextFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String userId = request.getHeader(CommonConstants.HEADER_USER_ID);
        String username = request.getHeader(CommonConstants.HEADER_USERNAME);
        String role = request.getHeader(CommonConstants.HEADER_ROLE);
        try {
            if (StringUtils.hasText(userId)) {
                UserContext.set(Long.valueOf(userId), username, role);
            }
            chain.doFilter(request, response);
        } finally {
            UserContext.clear();
        }
    }
}
