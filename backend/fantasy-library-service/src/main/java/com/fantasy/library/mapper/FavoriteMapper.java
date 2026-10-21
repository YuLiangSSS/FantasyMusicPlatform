package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.Favorite;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FavoriteMapper extends BaseMapper<Favorite> {
}
