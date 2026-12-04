package com.macro.mall.sdc.e7;

import com.github.pagehelper.PageHelper;
import com.macro.mall.mapper.OmsOrderMapper;
import com.macro.mall.model.OmsOrderExample;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.orderquery.*;
import com.macro.mall.portal.service.OmsPortalOrderService;
import com.macro.mall.portal.service.UmsMemberService;
import com.macro.mall.portal.service.impl.OmsPortalOrderServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 订单只读问答的离线单元测试：用 lambda 替身验证解析与护栏，不连数据库、不调模型。 */
class OrderQueryTest {
    @AfterEach
    void cleanPage() {
        PageHelper.clearPage();
    }

    @Test
    void ordinaryKeywordsMapStatusAndAmount() {
        var portal = mock(OmsPortalOrderService.class);
        when(portal.list(any(OrderQueryCriteria.class), anyInt(), anyInt())).thenReturn(List.of());
        var service = new ExistingOrderQueryService(portal);
        record Case(String text, OrderQueryCriteria expected) {}
        for (var c : List.of(
                new Case("查一下我的待发货订单", new OrderQueryCriteria(1, null)),
                new Case("我有哪些已完成的订单", new OrderQueryCriteria(3, null)),
                new Case("金额低于500元的订单", new OrderQueryCriteria(null, new BigDecimal("500"))),
                new Case("金额不到3000元的订单", new OrderQueryCriteria(null, new BigDecimal("3000"))),
                new Case("金额在300元以下的订单", new OrderQueryCriteria(null, new BigDecimal("300"))),
                new Case("1200块以下的订单", new OrderQueryCriteria(null, new BigDecimal("1200"))),
                new Case("待发货且金额低于5000元的订单", new OrderQueryCriteria(1, new BigDecimal("5000"))))) {
            var result = service.query(OrderQueryRequest.text(c.text(), 1, 20));
            assertEquals(OrderQueryResult.Status.OK, result.status(), c.text());
            assertEquals(c.expected(), result.criteria(), c.text());
            verify(portal).list(c.expected(), 1, 20);
        }
        // 同义词不是关键词，普通路径如实返回 UNSUPPORTED，不臆造条件。
        var miss = service.query(OrderQueryRequest.text("帮我查查还没发货的订单", 1, 20));
        assertEquals(OrderQueryResult.Status.UNSUPPORTED, miss.status());
    }

    @Test
    void bothImplementationsUseSameStructuredQuery() {
        var portal = mock(OmsPortalOrderService.class);
        var criteria = new OrderQueryCriteria(1, new BigDecimal("5000"));
        when(portal.list(criteria, 1, 20)).thenReturn(List.of());
        var existing = new ExistingOrderQueryService(portal);
        var llm = new LlmOrderQueryService(existing, (s, u) -> {
            throw new AssertionError("structured request must skip model");
        });
        for (OrderQueryService service : List.of(existing, llm)) {
            var result = service.query(OrderQueryRequest.structured(criteria, 1, 20));
            assertEquals(OrderQueryResult.Status.OK, result.status());
        }
        verify(portal, times(2)).list(criteria, 1, 20);
    }

    @Test
    void llmParsesStatusAndAmountWithoutGeneratingOrders() {
        var portal = mock(OmsPortalOrderService.class);
        var criteria = new OrderQueryCriteria(1, new BigDecimal("5000"));
        when(portal.list(criteria, 1, 20)).thenReturn(List.of());
        var service = new LlmOrderQueryService(new ExistingOrderQueryService(portal),
                (s, u) -> "{\"action\":\"query\",\"status\":1,\"amount_lt\":5000}");
        var result = service.query(OrderQueryRequest.text("待发货且金额低于5000元", 1, 20));
        assertEquals(OrderQueryResult.Status.OK, result.status());
        assertEquals("llm", result.source());
        assertEquals(criteria, result.criteria());
        verify(portal).list(criteria, 1, 20);
    }

    @Test
    void rejectsInvalidModelOutputBeforeQuery() {
        var portal = mock(OmsPortalOrderService.class);
        for (String output : List.of(
                "not json", "{}", "{\"action\":\"update\"}", "{\"action\":\"delete\"}",
                "{\"action\":\"query\",\"status\":7}", "{\"action\":\"query\",\"amount_lt\":-1}",
                "{\"action\":\"query\",\"amount_lt\":\"10\"}", "{\"action\":\"query\",\"status\":1.5}",
                "{\"action\":\"query\",\"extra\":1}", "{\"action\":\"query\"}",
                " ".repeat(4100) + "{\"action\":\"query\",\"status\":1}")) {
            var service = new LlmOrderQueryService(new ExistingOrderQueryService(portal), (s, u) -> output);
            assertEquals(OrderQueryResult.Status.UNSUPPORTED,
                    service.query(OrderQueryRequest.text("查询", 1, 20)).status(), output);
        }
        verifyNoInteractions(portal);
    }

    @Test
    void modelFailureIsExplicitAndNeverFallsBack() {
        var portal = mock(OmsPortalOrderService.class);
        var service = new LlmOrderQueryService(new ExistingOrderQueryService(portal),
                (s, u) -> { throw new IllegalStateException("secret-key"); });
        var result = service.query(OrderQueryRequest.text("待发货订单", 1, 20));
        assertEquals(OrderQueryResult.Status.UNAVAILABLE, result.status());
        assertFalse(result.message().contains("secret-key"));
        verifyNoInteractions(portal);
    }

    @Test
    void boundsAndOrdinaryKeywordsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new OrderQueryCriteria(null, null));
        assertThrows(IllegalArgumentException.class, () -> new OrderQueryCriteria(6, null));
        assertThrows(IllegalArgumentException.class, () -> new OrderQueryCriteria(null, new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class, () -> new OrderQueryCriteria(null, new BigDecimal("100000000")));
        assertThrows(IllegalArgumentException.class, () -> new OrderQueryCriteria(null, new BigDecimal("0.001")));
        assertThrows(IllegalArgumentException.class, () -> OrderQueryRequest.text("x", 0, 20));
        assertThrows(IllegalArgumentException.class, () -> OrderQueryRequest.text("x", 1, 101));
        assertThrows(IllegalArgumentException.class,
                () -> new OrderQueryRequest("x", new OrderQueryCriteria(1, null), 1, 20));
        assertEquals(0, new OrderQueryCriteria(0, BigDecimal.ZERO).status());
    }

    @Test
    void serviceScopesToCurrentMemberAndFiltersInSql() {
        var memberService = mock(UmsMemberService.class);
        var member = new UmsMember();
        member.setId(1L);
        when(memberService.getCurrentMember()).thenReturn(member);
        var mapper = mock(OmsOrderMapper.class);
        var service = new OmsPortalOrderServiceImpl();
        ReflectionTestUtils.setField(service, "memberService", memberService);
        ReflectionTestUtils.setField(service, "orderMapper", mapper);
        when(mapper.selectByExample(any())).thenAnswer(invocation -> {
            OmsOrderExample example = invocation.getArgument(0);
            var values = example.getOredCriteria().get(0).getAllCriteria();
            assertEquals(List.of("delete_status =", "member_id =", "status =", "total_amount <"),
                    values.stream().map(OmsOrderExample.Criterion::getCondition).toList());
            assertEquals(0, values.get(0).getValue());
            assertEquals(1L, values.get(1).getValue());
            assertEquals(1, values.get(2).getValue());
            assertEquals(new BigDecimal("5000"), values.get(3).getValue());
            assertEquals(2, PageHelper.getLocalPage().getPageNum());
            return List.of();
        });
        service.list(new OrderQueryCriteria(1, new BigDecimal("5000")), 2, 3);
        verify(mapper).selectByExample(any());
    }
}
