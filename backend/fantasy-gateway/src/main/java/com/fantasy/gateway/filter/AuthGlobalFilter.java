package com.fantasy.gateway.filter;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.IdentitySigner;
import com.fantasy.common.security.JwtProperties;
import com.fantasy.common.security.JwtUser;
import com.fantasy.common.security.JwtUtil;
import com.fantasy.common.util.JsonUtils;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * 全局 JWT 鉴权过滤器：
 * <ul>
 *     <li>白名单接口直接放行（登录、注册、曲库浏览、静态资源）</li>
 *     <li>校验 token 合法性与 Redis 登出黑名单</li>
 *     <li>把用户信息以请求头方式透传给下游微服务</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthGlobalFilter implements GlobalFilter, Ordered {

    private final JwtUtil jwtUtil;
    private final JwtProperties jwtProperties;
    private final ReactiveStringRedisTemplate redisTemplate;

    /** 与下游服务共享的身份签名密钥（fantasy.internal.key） */
    @Value("${fantasy.internal.key:}")
    private String internalKey;

    @PostConstruct
    void checkInternalKey() {
        if (!IdentitySigner.isUsable(internalKey)) {
            throw new IllegalStateException("fantasy.internal.key 未配置或仍是随仓库公开的示例值，网关无法签发可信身份头。"
                    + "请注入环境变量 FANTASY_INTERNAL_KEY（>=16 位随机串）；本地开发用 scripts\\start-dev.ps1 启动会自动生成");
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        HttpMethod method = request.getMethod();
        String path = request.getURI().getPath();

        // 先剥离客户端伪造的身份头
        ServerHttpRequest clean = stripIdentityHeaders(request);

        if (HttpMethod.OPTIONS.equals(method) || isPublic(method, path)) {
            return chain.filter(exchange.mutate().request(clean).build());
        }

        String token = request.getHeaders().getFirst(jwtProperties.getHeader());
        JwtUser user = jwtUtil.parse(token);
        if (user == null) {
            return unauthorized(exchange, "登录状态已失效，请重新登录");
        }

        Mono<Boolean> blacklisted = user.getJti() == null
                ? Mono.just(false)
                : redisTemplate.hasKey(RedisKeys.tokenBlacklist(user.getJti())).onErrorReturn(false);

        return blacklisted.flatMap(blocked -> {
            if (Boolean.TRUE.equals(blocked)) {
                return unauthorized(exchange, "登录状态已失效，请重新登录");
            }
            // 申诉系统：被封禁用户的会话仅放行申诉相关接口，其余返回 403
            Mono<Boolean> banned = redisTemplate.opsForSet().isMember(RedisKeys.BANNED_USER_IDS,
                    String.valueOf(user.getUserId())).onErrorReturn(false);
            return banned.flatMap(isBanned -> {
                if (Boolean.TRUE.equals(isBanned) && !isAppealAllowed(path)) {
                    return forbidden(exchange, "账号已被封禁，仅可提交申诉或退出登录");
                }
                ServerHttpRequest mutated = clean.mutate()
                        .header(CommonConstants.HEADER_USER_ID, String.valueOf(user.getUserId()))
                        .header(CommonConstants.HEADER_USERNAME, safe(user.getUsername()))
                        .header(CommonConstants.HEADER_ROLE, safe(user.getRole()))
                        .headers(headers -> {
                            // 身份头必须带签名：下游只认网关签过的 X-User-*，直连业务端口伪造无效
                            long timestamp = IdentitySigner.nowSeconds();
                            headers.set(CommonConstants.HEADER_USER_TS, String.valueOf(timestamp));
                            headers.set(CommonConstants.HEADER_USER_SIGN, IdentitySigner.sign(internalKey,
                                    user.getUserId(), safe(user.getUsername()), safe(user.getRole()), timestamp));
                        })
                        .build();
                return chain.filter(exchange.mutate().request(mutated).build());
            });
        });
    }

    /** 无需登录即可访问的接口 */
    private boolean isPublic(HttpMethod method, String path) {
        if (path.startsWith("/api/auth/")) {
            return true;
        }
        if (path.startsWith("/api/music/")) {
            return true;
        }
        if (path.startsWith("/uploads/")) {
            return true;
        }
        if (path.startsWith("/api/meta/")) {
            return true;
        }
        return path.startsWith("/actuator/health");
    }

    /** 封禁用户仍可访问的白名单接口（申诉、查看自身信息、退出登录） */
    private boolean isAppealAllowed(String path) {
        return path.startsWith("/api/user/appeals")
                || path.startsWith("/api/user/me")
                || path.startsWith("/api/auth/logout");
    }

    private Mono<Void> forbidden(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = JsonUtils.toJson(Result.error(403, message)).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    private ServerHttpRequest stripIdentityHeaders(ServerHttpRequest request) {
        return request.mutate()
                .headers(headers -> {
                    headers.remove(CommonConstants.HEADER_USER_ID);
                    headers.remove(CommonConstants.HEADER_USERNAME);
                    headers.remove(CommonConstants.HEADER_ROLE);
                    // 身份头签名必须由网关重新签发，客户端自带的签名一律丢弃
                    headers.remove(CommonConstants.HEADER_USER_TS);
                    headers.remove(CommonConstants.HEADER_USER_SIGN);
                    // 剥离客户端伪造的内部接口密钥头，防止外部越权调用消息中心内部接口
                    headers.remove(CommonConstants.HEADER_INTERNAL_KEY);
                })
                .build();
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = JsonUtils.toJson(Result.error(401, message)).getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    private String safe(String value) {
        return StringUtils.hasText(value) ? value : "";
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
