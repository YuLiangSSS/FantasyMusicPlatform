package com.fantasy.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.user.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    /**
     * 原子延长 VIP 到期时间：新到期 = max(now, 原有效期(仅原会员且未过期时)) + days。
     *
     * <p>必须一条 SQL 算完：先查 user 再算再 updateById 的写法，在两笔订单并发支付时会都基于同一份旧快照
     * 计算并绝对覆盖，后提交者赢，用户少拿另一笔已付订单的天数。</p>
     *
     * <p>注意赋值顺序：MySQL 单表 UPDATE 从左到右求值且引用已被更新的列，
     * 所以要先写 vip_expire_time（此时 vip_type 还是旧值）再写 vip_type，否则判断「原会员是否过期」会用错。</p>
     */
    @Update("""
            UPDATE t_user
            SET vip_expire_time = DATE_ADD(
                    GREATEST(
                        CASE WHEN vip_type IS NOT NULL AND vip_type <> 'NORMAL'
                             THEN COALESCE(vip_expire_time, NOW())
                             ELSE NOW() END,
                        NOW()),
                    INTERVAL #{days} DAY),
                vip_type = #{tier}
            WHERE id = #{id}
            """)
    int extendVip(@Param("id") Long id, @Param("days") int days, @Param("tier") String tier);
}
