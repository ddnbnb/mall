package com.macro.mall.portal.orderquery;

/** 订单只读自然语言查询的统一入口；普通与 LLM 两种实现共享同一受控查询。 */
public interface OrderQueryService {
    OrderQueryResult query(OrderQueryRequest request);
}
