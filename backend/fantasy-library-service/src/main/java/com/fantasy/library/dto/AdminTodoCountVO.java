package com.fantasy.library.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 管理员待办数量（后台导航红点）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AdminTodoCountVO {
    private long total;
    private long unread;
}
