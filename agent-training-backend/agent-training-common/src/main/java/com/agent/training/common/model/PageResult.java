package com.agent.training.common.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.function.Function;

/**
 * 通用分页返回结构（后端统一使用）。
 *
 * @param <T> 列表元素类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> {
    /**
     * 当前页数据
     */
    private List<T> items;

    /**
     * 总记录数（用于前端分页）
     */
    private long total;

    /**
     * 当前页码（从 1 开始）
     */
    private int page;

    /**
     * 每页大小
     */
    private int pageSize;

    public <R> PageResult<R> map(Function<? super T, R> mapper) {
        List<R> mappedItems = items == null ? List.of() : items.stream().map(mapper).toList();
        return new PageResult<>(mappedItems, total, page, pageSize);
    }
}
