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

    /** 黑名单/封禁状态查询失败时的内部标记：不对外暴露，只用于走 503 分支 */
    private static final String AUTH_UNAVAILABLE = "__auth_unavailable__";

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
                    + "请注入环境变量 FANTASY_INTERNAL_KEY（>=16 位随机串）；"
                    + "本地开发在源码工程里直接 Run（或 scripts\\start-dev.ps1）会自动生成 .tools\\dev-internal-key.txt");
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
            // 公开接口不强制登录，但**带了合法 token 时仍要转发身份**：
            // 播放权益（VIP / 已购收费单曲）、个性化推荐都依赖 X-User-*；
            // 之前整段剥掉身份，导致 VIP 用户播 VIP 歌也只拿到 30 秒试听
            String token = request.getHeaders().getFirst(jwtProperties.getHeader());
            JwtUser user = jwtUtil.parse(token);
            if (user == null) {
                return chain.filter(exchange.mutate().request(clean).build());
            }
            return canForwardIdentity(user).flatMap(ok -> chain.filter(exchange.mutate()
                    .request(ok ? withIdentity(clean, user) : clean).build()));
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

        // 令牌版本校验（ACC-04 改密强制下线）：Redis 中用户当前版本比 token 里的 tv 大，说明是改密前的旧令牌
        Mono<String> versionCheck = redisTemplate.opsForValue()
                .get(RedisKeys.tokenVersion(user.getUserId()))
                .map(v -> {
                    int current;
                    try {
                        current = Integer.parseInt(v.trim());
                    } catch (NumberFormatException ignore) {
                        return "";
                    }
                    int tokenVer = user.getTokenVersion() == null ? 0 : user.getTokenVersion();
                    return tokenVer < current ? "密码已修改，请重新登录" : "";
                })
                .defaultIfEmpty("")
                .onErrorResume(e -> {
                    log.error("[鉴权] Redis 不可用，令牌版本校验按拒绝处理：{}", e.getMessage());
                    return Mono.just(AUTH_UNAVAILABLE);
                });

        return Mono.zip(blacklistCheck, versionCheck).flatMap(tuple -> {
            String reason = !tuple.getT1().isEmpty() ? tuple.getT1() : tuple.getT2();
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
                return chain.filter(exchange.mutate().request(withIdentity(clean, user)).build());
            });
        });
    }

    /**
     * 公开接口上「能否安全转发身份」：token 已登出（黑名单）或账号被封禁时不转发，
     * 退化为匿名访问；Redis 异常时同样退化为匿名，不阻塞公开接口。
     */
    private Mono<Boolean> canForwardIdentity(JwtUser user) {
        Mono<Boolean> blacklisted = user.getJti() == null
                ? Mono.just(false)
                : redisTemplate.hasKey(RedisKeys.tokenBlacklist(user.getJti()))
                        .map(Boolean.TRUE::equals)
                        .onErrorReturn(true);
        return blacklisted.flatMap(black -> {
            if (Boolean.TRUE.equals(black)) {
                return Mono.just(false);
            }
            long nowSeconds = java.time.Instant.now().getEpochSecond();
            return redisTemplate.opsForZSet()
                    .score(RedisKeys.BANNED_USERS, String.valueOf(user.getUserId()))
                    .map(score -> score == null || score <= nowSeconds)
                    .defaultIfEmpty(true)
                    .onErrorReturn(true);
        });
    }

    /** 把已解析的用户身份写进带签名的 X-User-* 头 */
    private ServerHttpRequest withIdentity(ServerHttpRequest request, JwtUser user) {
        return request.mutate()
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
        // 独立后台登录入口（SRS ACC-02）：登录本身无需令牌
        if (path.startsWith("/api/admin/auth/")) {
            return true;
        }
        // 一起听 WebSocket（SRS REC-01）：浏览器握手带不了 Authorization 头，
        // token 由 user-service 在握手阶段校验，网关这里直接放行
        if (path.startsWith("/ws/")) {
            return true;
        }
        if (path.startsWith("/api/music/")) {
            // 歌手累计打赏、以及「取一条广告 / 广告列表」是公开信息（未登录也能看到），
            // 必须在下面的「需登录」前缀之前放行
            if (path.equals("/api/music/tips/summary")
                    || path.equals("/api/music/ads/next")
                    || path.equals("/api/music/ads/list")) {
                return true;
            }
            // 试听 / 播放流水上报（POST）需要用户身份：未登录按匿名，但已登录必须透传
            if (path.startsWith("/api/music/songs/")
                    && (path.endsWith("/preview") || path.endsWith("/play-record"))
                    && !HttpMethod.GET.equals(method)) {
                return false;
            }
            // 关注 / 取关歌手是写操作，必须带登录态：公开会被当成匿名，下游拿不到 userId。
            // GET /api/music/artists/{id} 仍然公开（未登录只看歌手资料与粉丝数）
            if (path.startsWith("/api/music/artists/") && path.endsWith("/follow")
                    && !HttpMethod.GET.equals(method)) {
                return false;
            }
            // 曲库后台（/api/music/admin/**）、创作者中心（/api/music/creator/**）、
            // 收费单曲购买（/api/music/purchase/**）、打赏（/api/music/tips/**）
            // 与广告解锁（/api/music/ads/**）必须带登录态：
            // 整段放行的话网关不会透传 X-User-*，后台会一直 403、购买/打赏/解锁也拿不到「我」；
            // 其余曲库读接口保持公开（带 token 时仍会转发身份，VIP/已购权益才生效）
            return !path.startsWith("/api/music/admin/")
                    && !path.startsWith("/api/music/creator/")
                    && !path.startsWith("/api/music/purchase/")
                    && !path.startsWith("/api/music/tips/")
                    && !path.startsWith("/api/music/ads/");
        }
        if (path.startsWith("/uploads/")) {
            return true;
        }
        if (path.startsWith("/api/meta/")) {
            return true;
        }
        // 支付宝/微信异步回调：调用方是支付平台的服务器，没有登录态，靠签名校验保证可信
        if (path.startsWith("/api/user/pay/")) {
            return true;
        }
        // 平台公告首页展示：当前生效公告列表，未登录访客也能看到
        if (path.equals("/api/library/notices/active")) {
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
