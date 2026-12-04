package com.macro.mall.portal.orderquery;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/** 查询结果。订单事实（id/单号/状态/金额/时间）全部来自数据库，不来自模型。 */
public record OrderQueryResult(Status status, String source, OrderQueryCriteria criteria,
                               List<OrderSummary> orders, String message) {
    public enum Status { OK, UNSUPPORTED, UNAVAILABLE }

    public record OrderSummary(Long id, String orderSn, Integer status, BigDecimal totalAmount, Date createTime) {}

    public static OrderQueryResult failure(Status status, String message) {
        return new OrderQueryResult(status, "llm", null, List.of(), message + "；可改用普通订单查询");
    }
}
