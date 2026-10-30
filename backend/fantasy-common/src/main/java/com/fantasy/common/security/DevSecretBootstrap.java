package com.fantasy.common.security;

import org.apache.commons.logging.Log;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.Profiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * 本地开发（IDE 里直接 Run）用的密钥引导。
 *
 * <p>背景：{@code fantasy.jwt.secret} / {@code fantasy.internal.key} 在仓库里只留下空占位
 * （历史示例值已随代码公开，任何人拿到都能伪造登录态和网关身份头），缺失时服务**故意**启动失败。
 * 命令行方式由 {@code scripts\start-dev.ps1} 生成密钥并通过 {@code -D} 传入，但同事在 IDEA 里
 * 点「Run Application」时没有任何地方注入，四个服务就会全部起不来。</p>
 *
 * <p>这个 {@link EnvironmentPostProcessor} 只解决「本地源码工程内直接 Run」的场景：</p>
 * <ol>
 *   <li>只有当前工作目录（或其上级）确实是本仓库源码根（存在 {@code backend/pom.xml}）时才生效，
 *       服务器上的 jar（{@code /opt/fantasy}）永远命中不了这个条件，生产环境仍然严格失败；</li>
 *   <li>{@code prod} profile 下一律跳过；</li>
 *   <li>只填补**完全没有配置**的项：环境变量 / {@code -D} / 配置文件里已经写了值（哪怕写错、过长过短、
 *       或仍是历史示例值）都不覆盖，继续交给 {@link JwtUtil}、{@code UserContextFilter} 报错；</li>
 *   <li>值来自 {@code .tools\dev-jwt-secret.txt} / {@code .tools\dev-internal-key.txt}
 *       （与 {@code scripts\start-dev.ps1} 共用同一组文件，已 gitignore），首次运行随机生成，
 *       因此四个服务拿到的密钥一致，命令行启动和 IDE 启动签出的 token 也互相通用。</li>
 * </ol>
 *
 * <p>需要关掉时设置 {@code -Dfantasy.dev-secrets.enabled=false}
 * （或环境变量 {@code FANTASY_DEV_SECRETS_ENABLED=false}），
 * 需要换目录时设置 {@code -Dfantasy.dev.root=...}。</p>
 */
public class DevSecretBootstrap implements EnvironmentPostProcessor, Ordered {

    private static final String ENABLED_PROPERTY = "fantasy.dev-secrets.enabled";
    private static final String ROOT_PROPERTY = "fantasy.dev.root";
    private static final String JWT_FILE = "dev-jwt-secret.txt";
    private static final String INTERNAL_FILE = "dev-internal-key.txt";

    private final Log log;

    public DevSecretBootstrap(DeferredLogFactory logFactory) {
        this.log = logFactory.getLog(DevSecretBootstrap.class);
    }

    @Override
    public int getOrder() {
        // 要晚于配置文件加载，才能判断「用户是否真的配过值」
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            return;
        }
        if (!Boolean.parseBoolean(environment.getProperty(ENABLED_PROPERTY, "true"))) {
            return;
        }
        Path root = findProjectRoot(environment);
        if (root == null) {
            return;
        }

        Map<String, Object> values = new LinkedHashMap<>();
        collect(environment, values, root, "fantasy.jwt.secret", "FANTASY_JWT_SECRET", JWT_FILE,
                48, value -> value.getBytes(StandardCharsets.UTF_8).length >= 32
                        && !JwtUtil.LEGACY_DEFAULT_SECRET.equals(value), ">=32 字节且不是历史示例值");
        collect(environment, values, root, "fantasy.internal.key", "FANTASY_INTERNAL_KEY", INTERNAL_FILE,
                24, IdentitySigner::isUsable, ">=16 位且不是历史示例值");

        if (!values.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource("fantasyDevSecrets", values));
        }
    }

    private void collect(ConfigurableEnvironment environment, Map<String, Object> values, Path root,
                         String propertyName, String envName, String fileName,
                         int randomBytes, Predicate<String> usable, String requirement) {
        if (hasText(environment.getProperty(propertyName)) || hasText(environment.getProperty(envName))) {
            return;
        }
        Path file = root.resolve(".tools").resolve(fileName);
        Optional<String> value = loadOrCreate(file, randomBytes, usable);
        if (value.isEmpty()) {
            return;
        }
        // 同时给出 Spring 属性名与环境变量名两份，避免各模块 application.yml 占位写法差异影响解析
        values.put(propertyName, value.get());
        values.put(envName, value.get());
        log.warn("[开发密钥] 未配置 " + envName + "，已使用 " + root.relativize(file)
                + " 中的本地随机密钥（仅本地开发；生产必须通过环境变量注入 " + requirement + "）");
    }

    private Optional<String> loadOrCreate(Path file, int randomBytes, Predicate<String> usable) {
        if (Files.isRegularFile(file)) {
            try {
                String saved = Files.readString(file, StandardCharsets.UTF_8).trim();
                if (usable.test(saved)) {
                    return Optional.of(saved);
                }
                log.warn("[开发密钥] " + file + " 内容不可用（" + "长度不足或仍是历史示例值），将重新生成");
            } catch (IOException e) {
                log.warn("[开发密钥] 读取 " + file + " 失败：" + e.getMessage());
            }
        }
        String generated = randomSecret(randomBytes);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, generated, StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE);
            restrictPermissions(file);
            return Optional.of(generated);
        } catch (FileAlreadyExistsException e) {
            // 并发启动（四个服务同时起来）时另一个进程刚写完，直接复用它的值
            try {
                String saved = Files.readString(file, StandardCharsets.UTF_8).trim();
                if (usable.test(saved)) {
                    return Optional.of(saved);
                }
            } catch (IOException ignored) {
                // 落到下面的告警
            }
            log.warn("[开发密钥] " + file + " 已被其他进程创建但内容不可用，本次跳过自动注入");
            return Optional.empty();
        } catch (IOException e) {
            log.warn("[开发密钥] 写入 " + file + " 失败：" + e.getMessage() + "（请改用环境变量注入）");
            return Optional.empty();
        }
    }

    private static String randomSecret(int bytes) {
        byte[] buffer = new byte[bytes];
        new java.security.SecureRandom().nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    private static void restrictPermissions(Path file) {
        try {
            Files.setPosixFilePermissions(file,
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows 等不支持 POSIX 权限的文件系统：文件本来就在 gitignore 的 .tools 目录里
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * 定位本仓库源码根：从工作目录向上找带 {@code backend/pom.xml} 的目录。
     * 找不到就认为不是「本地源码工程」（例如服务器上运行的 jar），直接不启用。
     */
    private static Path findProjectRoot(ConfigurableEnvironment environment) {
        String explicit = environment.getProperty(ROOT_PROPERTY);
        if (hasText(explicit)) {
            Path path = Paths.get(explicit.trim()).toAbsolutePath().normalize();
            return Files.isDirectory(path) ? path : null;
        }
        Path dir = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        for (int depth = 0; depth < 6 && dir != null; depth++) {
            if (Files.isRegularFile(dir.resolve("backend").resolve("pom.xml"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        return null;
    }
}
