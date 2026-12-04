package com.macro.mall.portal.orderquery;

/** 只提供文本或结构化条件之一，二者不可同时为空或同时非空；分页有界。 */
public record OrderQueryRequest(String text, OrderQueryCriteria criteria, int pageNum, int pageSize) {
    public OrderQueryRequest {
        if ((text == null) == (criteria == null))
            throw new IllegalArgumentException("只提供文本或结构化条件之一");
        if (text != null && (text.isBlank() || text.length() > 1000))
            throw new IllegalArgumentException("文本长度为1–1000");
        if (pageNum < 1 || pageNum > 100000 || pageSize < 1 || pageSize > 100)
            throw new IllegalArgumentException("分页越界");
    }

    public static OrderQueryRequest text(String text, int page, int size) {
        return new OrderQueryRequest(text, null, page, size);
    }

    public static OrderQueryRequest structured(OrderQueryCriteria criteria, int page, int size) {
        return new OrderQueryRequest(null, criteria, page, size);
    }
}
