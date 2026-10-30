package com.fantasy.common.security;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 本地开发密钥兜底：从项目根的 {@code .tools/dev-*.txt} 读取 JWT / 内部调用密钥。
 *
 * <p>为什么需要它：密钥既然不允许有仓库内置默认值（默认值等于公开的伪造能力），
 * 那么「在 IDEA 里直接点 Run 跑 main 类」就必须有另一条合法来源。这里约定：
 * <ul>
 *   <li>只有在**非 prod** 且能从当前工作目录向上找到 `.tools/` 目录时才生效；</li>
 *   <li>文件不存在就生成一份写入 `.tools/`，四个服务共用同一份，互相签发的 token / 身份头才对得上；</li>
 *   <li>生产环境（{@code spring.profiles.active=prod}）永远不会走这里，缺少环境变量仍然启动失败。</li>
 * </ul>
 * 文件已随 `.tools/` 一起被 gitignore，换机器时由 `scripts\start-dev.ps1` 或本类首次运行时生成。
 */
public final class LocalDevSecrets {

    private static final String TOOLS_DIR = ".tools";
    /** 从工作目录向上找多少层：IDEA 的工作目录可能是模块目录，也可能是项目根 */
    private static final int SEARCH_DEPTH = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private LocalDevSecrets() {
    }

    /** 本地开发 JWT 密钥；找不到/不可写时返回 null（调用方继续走 fail-fast） */
    public static String jwtSecret() {
        return resolve("dev-jwt-secret.txt", 32, 48);
    }

    /** 本地开发内部调用密钥；找不到/不可写时返回 null */
    public static String internalKey() {
        return resolve("dev-internal-key.txt", 16, 32);
    }

    private static String resolve(String fileName, int minLength, int randomBytes) {
        Path dir;
        try {
            dir = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        } catch (Exception e) {
            return null;
        }
        for (int i = 0; i <= SEARCH_DEPTH && dir != null; i++) {
            Path toolsDir = dir.resolve(TOOLS_DIR);
            if (Files.isDirectory(toolsDir)) {
                Path file = toolsDir.resolve(fileName);
                try {
                    if (Files.isRegularFile(file)) {
                        String saved = Files.readString(file).trim();
                        if (saved.length() >= minLength) {
                            return saved;
                        }
                    } else {
                        return createNew(file, randomBytes);
                    }
                } catch (IOException e) {
                    return null;
                }
            }
            dir = dir.getParent();
        }
        return null;
    }

    private static String createNew(Path file, int randomBytes) throws IOException {
        byte[] raw = new byte[randomBytes];
        RANDOM.nextBytes(raw);
        String value = Base64.getEncoder().encodeToString(raw);
        try {
            Files.writeString(file, value, StandardOpenOption.CREATE_NEW);
            return value;
        } catch (FileAlreadyExistsException e) {
            // 四个服务几乎同时启动时，另一个进程可能刚好先写了同一份密钥，直接用它的
            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            String existing = Files.readString(file).trim();
            return existing.length() >= 16 ? existing : null;
        }
    }
}
