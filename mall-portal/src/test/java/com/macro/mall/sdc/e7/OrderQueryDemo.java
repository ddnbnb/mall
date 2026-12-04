package com.macro.mall.sdc.e7;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.macro.mall.portal.orderquery.*;

/** 启动真实 portal，单条对比普通与 LLM 查询。用法：OrderQueryDemo existing|llm '文本' */
public final class OrderQueryDemo {
    private OrderQueryDemo() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !("existing".equals(args[0]) || "llm".equals(args[0]))) {
            throw new IllegalArgumentException("Usage: OrderQueryDemo existing|llm 'query text'");
        }
        try (var context = EvaluationSupport.openPortal()) {
            OrderQueryService service = "llm".equals(args[0])
                    ? context.getBean(LlmOrderQueryService.class)
                    : context.getBean(ExistingOrderQueryService.class);
            var result = service.query(OrderQueryRequest.text(args[1], 1, 20));
            System.out.println(new ObjectMapper().writerWithDefaultPrettyPrinter().writeValueAsString(result));
        }
    }
}
