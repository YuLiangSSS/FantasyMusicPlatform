package com.fantasy.common.result;

import lombok.Data;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * 分页响应
 */
@Data
public class PageResult<T> implements Serializable {

    private List<T> records = Collections.emptyList();
    private long total;
    private long page;
    private long size;
    private long pages;

    public static <T> PageResult<T> of(List<T> records, long total, long page, long size) {
        PageResult<T> p = new PageResult<>();
        p.records = records;
        p.total = total;
        p.page = page;
        p.size = size;
        p.pages = size <= 0 ? 0 : (total + size - 1) / size;
        return p;
    }

    public static <T> PageResult<T> empty(long page, long size) {
        return of(Collections.emptyList(), 0, page, size);
    }
}
