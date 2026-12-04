package com.macro.mall.portal.orderquery;

import com.macro.mall.model.OmsOrder;
import com.macro.mall.portal.service.OmsPortalOrderService;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 普通路径：确定性关键词 + 正则把文本映射成受控条件；结构化条件直接走同一查询。 */
@Service
@Primary
public class ExistingOrderQueryService implements OrderQueryService {
    private static final Map<String, Integer> STATUS_KEYWORDS = new LinkedHashMap<>();
    static {
        STATUS_KEYWORDS.put("待付款", 0);
        STATUS_KEYWORDS.put("待发货", 1);
        STATUS_KEYWORDS.put("已发货", 2);
        STATUS_KEYWORDS.put("已完成", 3);
        STATUS_KEYWORDS.put("已关闭", 4);
        STATUS_KEYWORDS.put("无效订单", 5);
    }
    // 金额严格小于：低于/不到/少于/以下 在数字前，或 数字(元|块)以下。
    private static final Pattern AMOUNT_BEFORE = Pattern.compile("(?:低于|不到|少于|以下)\\s*(\\d+(?:\\.\\d+)?)");
    private static final Pattern AMOUNT_AFTER = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:元|块)?\\s*以下");

    private final OmsPortalOrderService orders;

    public ExistingOrderQueryService(OmsPortalOrderService orders) {
        this.orders = orders;
    }

    @Override
    public OrderQueryResult query(OrderQueryRequest request) {
        OrderQueryCriteria criteria;
        if (request.criteria() != null) {
            criteria = request.criteria();
        } else {
            try {
                criteria = parseText(request.text());
            } catch (IllegalArgumentException ex) {
                return new OrderQueryResult(OrderQueryResult.Status.UNSUPPORTED, "existing", null,
                        List.of(), "普通查询未识别出订单状态或金额条件");
            }
        }
        List<OrderQueryResult.OrderSummary> result = orders.list(criteria, request.pageNum(), request.pageSize())
                .stream().map(this::summary).toList();
        return new OrderQueryResult(OrderQueryResult.Status.OK, "existing", criteria, result, "查询完成");
    }

    private OrderQueryResult.OrderSummary summary(OmsOrder o) {
        return new OrderQueryResult.OrderSummary(o.getId(), o.getOrderSn(), o.getStatus(),
                o.getTotalAmount(), o.getCreateTime());
    }

    private OrderQueryCriteria parseText(String text) {
        Integer status = null;
        for (Map.Entry<String, Integer> e : STATUS_KEYWORDS.entrySet()) {
            if (text.contains(e.getKey())) {
                status = e.getValue();
                break;
            }
        }
        BigDecimal amount = parseAmount(text);
        return new OrderQueryCriteria(status, amount);
    }

    private BigDecimal parseAmount(String text) {
        Matcher m = AMOUNT_BEFORE.matcher(text);
        if (m.find()) {
            return new BigDecimal(m.group(1));
        }
        m = AMOUNT_AFTER.matcher(text);
        if (m.find()) {
            return new BigDecimal(m.group(1));
        }
        return null;
    }
}
