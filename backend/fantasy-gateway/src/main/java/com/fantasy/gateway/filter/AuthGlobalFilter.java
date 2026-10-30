package com.fantasy.gateway.filter;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.IdentitySigner;
import com.fantasy.common.security.LocalDevSecrets;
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
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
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

    /** 黑名单/封禁状态查询失败时的内部标记：不对外暴露，只用于走 503 分支 */
    private static final String AUTH_UNAVAILABLE = "__auth_unavailable__";

    private final JwtUtil jwtUtil;
    private final JwtProperties jwtProperties;
    private final ReactiveStringRedisTemplate redisTemplate;
    private final Environment environment;

    /** 与下游服务共享的身份签名密钥（fantasy.internal.key） */
    @Value("${fantasy.internal.key:}")
    private String internalKey;

    @PostConstruct
    void checkInternalKey() {
        // 非生产环境（例如 IDEA 里直接 Run main 类）允许复用 .tools/dev-internal-key.txt，
        // 保证网关与三个业务服务拿到同一份密钥；生产环境仍然只认环境变量
        if (!IdentitySigner.isUsable(internalKey) && !environment.acceptsProfiles(Profiles.of("prod"))) {
            String local = LocalDevSecrets.internalKey();
            if (local != null) {
                log.info("[鉴权] 未配置 FANTASY_INTERNAL_KEY，使用 .tools/dev-internal-key.txt 作为本地开发密钥");
                internalKey = local;
            }
        }
        if (!IdentitySigner.isUsable(internalKey)) {
            throw new IllegalStateException("fantasy.internal.key 未配置或仍是随仓库公开的示例值，网关无法签发可信身份头。"
                    + "请注入环境变量 FANTASY_INTERNAL_KEY（>=16 位随机串），"
                    + "或先跑一次 scripts\\start-dev.ps1 生成 .tools/dev-internal-key.txt");
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        HttpMethod method = request.getMethod();

        // 路径先做安全检查再匹配白名单：白名单是前缀匹配，`/api/auth/../user/me` 这类路径
        // 会让「过滤器看到的前缀」和「实际被路由的资源」不一致，必须先拒绝掉
        String rawPath = request.getURI().getRawPath();
        if (isMalformedPath(rawPath)) {
            log.warn("[鉴权] 拒绝可疑路径 uri={}", rawPath);
            return badRequest(exchange, "非法请求路径");
        }
        String path = normalizePath(request);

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

        // 黑名单校验必须 fail-closed：Redis 不可用时若放行，已登出的 token 会全部复活
        Mono<String> blacklistCheck = user.getJti() == null
                ? Mono.just("")
                : redisTemplate.hasKey(RedisKeys.tokenBlacklist(user.getJti()))
                        .map(has -> Boolean.TRUE.equals(has) ? "登录状态已失效，请重新登录" : "")
                        .onErrorResume(e -> {
                            log.error("[鉴权] Redis 不可用，黑名单校验按拒绝处理：{}", e.getMessage());
                            return Mono.just(AUTH_UNAVAILABLE);
                        });

        return blacklistCheck.flatMap(reason -> {
            if (AUTH_UNAVAILABLE.equals(reason)) {
                return serviceUnavailable(exchange, "鉴权服务暂时不可用，请稍后重试");
            }
            if (!reason.isEmpty()) {
                return unauthorized(exchange, reason);
            }
            // 申诉系统：被封禁用户的会话仅放行申诉相关接口，其余返回 403。
            // 封禁状态存 ZSET（score=解封时间戳），到期即自动失效，无需定时任务。
            long nowSeconds = java.time.Instant.now().getEpochSecond();
            Mono<Boolean> banned = redisTemplate.opsForZSet()
                    .score(RedisKeys.BANNED_USERS, String.valueOf(user.getUserId()))
                    .map(score -> score != null && score > nowSeconds)
                    // ZSCORE 在成员不存在时返回空 Mono：必须补默认值，否则整条鉴权链不发射值，
                    // 网关会回一个 200 空响应（所有登录接口看起来「成功但没内容」）
                    .defaultIfEmpty(false)
                    .onErrorReturn(false);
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

    /** 出现这些片段的路径一律拒绝（路径穿越 / 重复斜杠 / 反斜杠 / 编码后的点 / 空字节） */
    private boolean isMalformedPath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return false;
        }
        String lower = rawPath.toLowerCase();
        if (lower.contains("//") || lower.contains("\\") || lower.contains("%2e") || lower.contains("%00")) {
            return true;
        }
        for (String segment : rawPath.split("/")) {
            if (".".equals(segment) || "..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    /** 归一化后的路径（去掉重复斜杠与点段），白名单匹配只用它 */
    private String normalizePath(ServerHttpRequest request) {
        try {
            String path = request.getURI().normalize().getPath();
            if (path == null || path.isEmpty()) {
                return "/";
            }
            return path;
        } catch (Exception e) {
            return request.getURI().getPath() == null ? "/" : request.getURI().getPath();
        }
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
        return writeJson(exchange, HttpStatus.UNAUTHORIZED, 401, message);
    }

    private Mono<Void> badRequest(ServerWebExchange exchange, String message) {
        return writeJson(exchange, HttpStatus.BAD_REQUEST, 400, message);
    }

    private Mono<Void> serviceUnavailable(ServerWebExchange exchange, String message) {
        return writeJson(exchange, HttpStatus.SERVICE_UNAVAILABLE, 503, message);
    }

    private Mono<Void> writeJson(ServerWebExchange exchange, HttpStatus status, int code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = JsonUtils.toJson(Result.error(code, message)).getBytes(StandardCharsets.UTF_8);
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
