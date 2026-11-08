package com.fantasy.user.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 客户端 IP 解析：网关会透传 X-Forwarded-For，反向代理可能带 X-Real-IP，
 * 直接访问本机服务时退化为 remoteAddr；拿不到统一返回 null，由调用方决定是否落库。
 */
public final class RequestIp {

    /** 与 t_sign_in_record.sign_ip 等字段长度保持一致 */
    public static final int MAX_LENGTH = 64;

    private RequestIp() {
    }

    /** 当前请求的客户端 IP，拿不到返回 null */
    public static String current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return resolve(attrs.getRequest());
        }
        return null;
    }

    /** 从指定请求解析客户端 IP */
    public static String resolve(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            return trim(forwarded.split(",")[0]);
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp)) {
            return trim(realIp);
        }
        return trim(request.getRemoteAddr());
    }

    private static String trim(String ip) {
        String value = ip == null ? "" : ip.trim();
        if (value.isEmpty() || "unknown".equalsIgnoreCase(value)) {
            return null;
        }
        return value.length() > MAX_LENGTH ? value.substring(0, MAX_LENGTH) : value;
    }
}
