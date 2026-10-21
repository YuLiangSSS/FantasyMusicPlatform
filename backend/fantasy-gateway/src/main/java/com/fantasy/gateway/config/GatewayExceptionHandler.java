package com.fantasy.gateway.config;

import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * 网关统一异常输出，避免 WebFlux 默认错误页破坏 JSON 结构。
 */
@Slf4j
@Component
@Order(-2)
public class GatewayExceptionHandler implements ErrorWebExceptionHandler {

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(ex);
        }
        int status = HttpStatus.INTERNAL_SERVER_ERROR.value();
        String message = "网关处理请求失败";
        if (ex instanceof ResponseStatusException rse) {
            status = rse.getStatusCode().value();
            message = status == 404 ? "请求的接口不存在" : "网关处理请求失败";
        }
        if (status >= 500) {
            log.error("[网关异常] {} {}", exchange.getRequest().getMethod(), exchange.getRequest().getURI(), ex);
        }
        response.setStatusCode(HttpStatus.valueOf(status));
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] bytes = ("{\"code\":" + status + ",\"message\":\"" + message + "\",\"timestamp\":"
                + System.currentTimeMillis() + "}").getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
