package com.macro.mall.portal.orderquery;

import java.math.BigDecimal;

/** 只读、受控的本人订单 AND 条件。边界对齐 oms_order 的 status / total_amount 存储。 */
public record OrderQueryCriteria(Integer status, BigDecimal amountLt) {
    public static final int STATUS_MIN = 0;
    public static final int STATUS_MAX = 5;

    public OrderQueryCriteria {
        if (status != null && (status < STATUS_MIN || status > STATUS_MAX))
            throw new IllegalArgumentException("订单状态必须为0–5");
        if (amountLt != null && (amountLt.signum() < 0
                || amountLt.compareTo(new BigDecimal("99999999.99")) > 0
                || amountLt.stripTrailingZeros().scale() > 2))
            throw new IllegalArgumentException("金额范围为0–99999999.99，最多两位小数");
        if (status == null && amountLt == null)
            throw new IllegalArgumentException("至少提供一个查询条件");
    }
}
