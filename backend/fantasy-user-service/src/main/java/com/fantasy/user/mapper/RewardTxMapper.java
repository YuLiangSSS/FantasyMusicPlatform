package com.fantasy.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.user.entity.RewardTx;
import org.apache.ibatis.annotations.Mapper;

/** 签到收益流水（SRS 2.12） */
@Mapper
public interface RewardTxMapper extends BaseMapper<RewardTx> {
}
