package com.fantasy.music.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.music.entity.SongPurchase;
import org.apache.ibatis.annotations.Mapper;

/** 收费单曲购买记录 Mapper（SRS VIP-03） */
@Mapper
public interface SongPurchaseMapper extends BaseMapper<SongPurchase> {
}
