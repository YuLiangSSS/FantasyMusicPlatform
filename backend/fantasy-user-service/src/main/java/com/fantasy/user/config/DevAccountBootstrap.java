package com.fantasy.user.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.user.entity.User;
import com.fantasy.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 非 prod 环境启动时补建演示管理员账号。
 *
 * <p>演示口令 {@code admin/admin123456} 不再写进建库脚本：任何全新部署（含生产）
 * 一启动就带一个公开口令的 ADMIN，等于留后门。这里用 {@code @Profile("!prod")} 兜住，
 * 本地/演示环境仍然开箱即用；生产环境请用 {@code scripts/seed_vip_accounts.py}
 * 或后台手工创建第一个管理员。</p>
 */
@Slf4j
@Component
@Profile("!prod")
@RequiredArgsConstructor
public class DevAccountBootstrap implements ApplicationRunner {

    private static final String DEMO_ADMIN_USERNAME = "admin";
    private static final String DEMO_ADMIN_EMAIL = "admin@demo.fm";
    /** admin123456 的 BCrypt 哈希 */
    private static final String DEMO_ADMIN_PASSWORD_HASH =
            "$2a$10$05z1Jt8KLLG8dq8DuiBL4ejaCbbliGsluw00itKkhG7AA6Jq8TRDO";

    private final UserMapper userMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, DEMO_ADMIN_USERNAME)
                .or()
                .eq(User::getEmail, DEMO_ADMIN_EMAIL));
        if (exists != null && exists > 0) {
            return;
        }
        User admin = new User();
        admin.setUsername(DEMO_ADMIN_USERNAME);
        admin.setPassword(DEMO_ADMIN_PASSWORD_HASH);
        admin.setPasswordSet(1);
        admin.setNickname("平台管理员");
        admin.setGender("UNKNOWN");
        admin.setEmail(DEMO_ADMIN_EMAIL);
        admin.setRole("ADMIN");
        admin.setStatus("NORMAL");
        admin.setWarningCount(0);
        admin.setVipType("NORMAL");
        try {
            userMapper.insert(admin);
            log.info("[dev] 已补建演示管理员账号 {}（口令见 README，仅非 prod 环境）", DEMO_ADMIN_USERNAME);
        } catch (RuntimeException e) {
            // 补建失败不能拖垮启动（例如用户名/邮箱被别的账号占用）
            log.warn("[dev] 演示管理员补建失败，请手工创建管理员账号：{}", e.getMessage());
        }
    }
}
