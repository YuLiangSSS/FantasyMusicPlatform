package com.fantasy.library.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 歌曲评论分页结果：根评论分页 + 每条根评论附带楼中楼回复
 */
@Data
public class CommentPageVO implements Serializable {

    private Long songId;

    /** 该歌曲全部评论数量（含楼中楼回复） */
    private Long total;

    /** 当前页码（从 1 开始，针对根评论分页） */
    private Long page;

    /** 每页根评论数量 */
    private Long size;

    /** 总页数（按 total 与 size 计算） */
    private Long pages;

    /** 当前页根评论（含 replies） */
    private List<CommentVO> records = new ArrayList<>();
}
