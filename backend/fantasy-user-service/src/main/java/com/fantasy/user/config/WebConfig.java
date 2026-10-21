package com.fantasy.user.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 本地文件（头像等）静态资源映射：/uploads/** → ${fantasy.upload.dir}
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Value("${fantasy.upload.dir:./uploads}")
    private String uploadDir;

    @Value("${fantasy.upload.url-prefix:/uploads}")
    private String urlPrefix;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
        String location = dir.toUri().toString();
        registry.addResourceHandler(urlPrefix + "/**")
                .addResourceLocations(location.endsWith("/") ? location : location + "/")
                .setCachePeriod(3600);
    }
}
