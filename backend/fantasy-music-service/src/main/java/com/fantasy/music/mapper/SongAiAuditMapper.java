package com.fantasy.music.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.music.entity.SongAiAudit;
import org.apache.ibatis.annotations.Mapper;

/** 歌曲 AI 审核记录 mapper */
@Mapper
public interface SongAiAuditMapper extends BaseMapper<SongAiAudit> {
}
