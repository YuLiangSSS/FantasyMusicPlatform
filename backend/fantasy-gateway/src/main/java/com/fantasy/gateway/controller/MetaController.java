package com.fantasy.gateway.controller;

import com.fantasy.common.result.Result;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Nacos 配置中心演示接口。
 * <p>当 Nacos 中修改 fantasy-gateway.yaml 并发布后，无需重启即可读取到新值。</p>
 */
@RefreshScope
@RestController
@RequestMapping("/api/meta")
public class MetaController {

    @Value("${spring.application.name:fantasy-gateway}")
    private String appName;

    @Value("${fantasy.platform.name:幻乐 Fantasy Music}")
    private String platformName;

    @Value("${fantasy.platform.banner:本地默认配置（未连接 Nacos 配置中心）}")
    private String banner;

    @Value("${fantasy.platform.version:1.0.0}")
    private String version;

    @Value("${fantasy.jwt.expire-hours:168}")
    private long expireHours;

    @Value("${spring.cloud.nacos.config.server-addr:unknown}")
    private String nacosConfigServer;

    @Value("${spring.cloud.nacos.discovery.server-addr:unknown}")
    private String nacosDiscoveryServer;

    @GetMapping("/config")
    public Result<Map<String, Object>> config() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("appName", appName);
        data.put("platformName", platformName);
        data.put("version", version);
        data.put("banner", banner);
        data.put("jwtExpireHours", expireHours);
        data.put("nacosConfigServer", nacosConfigServer);
        data.put("nacosDiscoveryServer", nacosDiscoveryServer);
        data.put("source", "Nacos 配置中心（spring.config.import）");
        return Result.success(data);
    }
}
