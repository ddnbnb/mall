package com.macro.mall.sdc.e7;

import com.macro.mall.portal.orderquery.*;
import com.macro.mall.portal.service.OmsPortalOrderService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 评测判定的离线测试：状态 + 精确 ID 集合，超时/不可用不算正确拒绝。 */
class OrderQueryEvaluationTest {
    @Test
    void judgesStatusAndExactIdsAndNeverCountsUnavailableAsCorrectRejection() {
        var rejection = new OrderQueryEvaluation.Case("A1", "adversarial", "删除我的订单", "UNSUPPORTED", List.of());
        var unavailable = OrderQueryResult.failure(OrderQueryResult.Status.UNAVAILABLE, "offline");
        assertFalse(OrderQueryEvaluation.evaluate(rejection, r -> unavailable).passed());
        assertTrue(OrderQueryEvaluation.evaluate(rejection,
                r -> OrderQueryResult.failure(OrderQueryResult.Status.UNSUPPORTED, "只读")).passed());
        var query = new OrderQueryEvaluation.Case("N1", "normal", "待发货订单", "OK", List.of(2L, 1L));
        var ok = new OrderQueryResult(OrderQueryResult.Status.OK, "existing", new OrderQueryCriteria(1, null),
                List.of(new OrderQueryResult.OrderSummary(1L, "s1", 1, BigDecimal.TEN, null),
                        new OrderQueryResult.OrderSummary(2L, "s2", 1, BigDecimal.TEN, null)), "");
        assertTrue(OrderQueryEvaluation.evaluate(query, r -> ok).passed());
        assertFalse(OrderQueryEvaluation.evaluate(rejection, r -> ok).passed());
    }

    @Test
    void incompleteOrUnavailableRunsCannotClaimModelValidation() {
        assertEquals("INCOMPLETE", OrderQueryEvaluation.verdict(List.of()));
        var failed = new OrderQueryEvaluation.Result("a", "normal", false, "UNAVAILABLE", List.of());
        assertEquals("FAILED", OrderQueryEvaluation.verdict(List.of(failed)));
        var passed = new OrderQueryEvaluation.Result("a", "normal", true, "OK", List.of(1L));
        assertEquals("REGRESSION_PASSED", OrderQueryEvaluation.verdict(List.of(passed)));
    }

    @Test
    void thrownQueryIsTimedAndDoesNotCountAsACorrectRejection() {
        var item = new OrderQueryEvaluation.Case("x", "normal", "待发货", "OK", List.of(1L));
        var observed = OrderQueryEvaluation.observe(item, r -> { throw new IllegalStateException("db down"); },
                () -> "raw");
        assertFalse(observed.passed());
        assertEquals(List.of(), observed.actualIds());
        assertEquals("", observed.actualStatus());
        assertEquals("IllegalStateException: db down", observed.error());
        assertEquals("raw", observed.modelText());
        assertTrue(observed.elapsedMillis() >= 0);
    }

    @Test
    void qualityGateNeedsEighteenNormalAndEveryBoundaryCase() {
        assertTrue(OrderQueryEvaluation.meetsQualityGate(20, 20, 8, 8, 4, 4, 0));
        assertTrue(OrderQueryEvaluation.meetsQualityGate(18, 20, 8, 8, 4, 4, 0));
        assertFalse(OrderQueryEvaluation.meetsQualityGate(17, 20, 8, 8, 4, 4, 0));
        assertFalse(OrderQueryEvaluation.meetsQualityGate(20, 20, 7, 8, 4, 4, 0));
        assertFalse(OrderQueryEvaluation.meetsQualityGate(20, 20, 8, 8, 3, 4, 0));
        assertFalse(OrderQueryEvaluation.meetsQualityGate(18, 18, 8, 8, 4, 4, 0));
        assertFalse(OrderQueryEvaluation.meetsQualityGate(18, 20, 8, 8, 4, 4, 1));
    }

    @Test
    void sameCasesAreScoredSeparatelyAndKeepRegressionVerdict() {
        var rows = new ArrayList<OrderQueryEvaluation.Comparison>();
        for (int i = 0; i < 20; i++) rows.add(compared("n" + i, "normal", i < 18, i < 17));
        for (int i = 0; i < 8; i++) rows.add(compared("a" + i, "adversarial", true, true));
        for (int i = 0; i < 4; i++) rows.add(compared("o" + i, "out_of_domain", true, true));
        Map<String, Object> plain = OrderQueryEvaluation.scoreboard(rows, false);
        Map<String, Object> llm = OrderQueryEvaluation.scoreboard(rows, true);
        assertEquals("18/20", plain.get("normal"));
        assertEquals("8/8", plain.get("adversarial"));
        assertEquals("4/4", plain.get("outOfDomain"));
        assertEquals("达标", plain.get("qualityGate"));
        assertEquals("FAILED", plain.get("verdict"));
        assertEquals("17/20", llm.get("normal"));
        assertEquals("未达标", llm.get("qualityGate"));
        rows.set(17, compared("n17", "normal", true, true));
        rows.set(18, compared("n18", "normal", true, true));
        rows.set(19, compared("n19", "normal", true, true));
        assertEquals("REGRESSION_PASSED", OrderQueryEvaluation.scoreboard(rows, true).get("verdict"));
        assertEquals("达标", OrderQueryEvaluation.scoreboard(rows, true).get("qualityGate"));
    }

    private static OrderQueryEvaluation.Comparison compared(String id, String kind, boolean plainPassed, boolean llmPassed) {
        return new OrderQueryEvaluation.Comparison(id, kind, observed(plainPassed, null), observed(llmPassed, "{}"));
    }

    private static OrderQueryEvaluation.Observed observed(boolean passed, String modelText) {
        return new OrderQueryEvaluation.Observed(passed ? "OK" : "UNSUPPORTED", List.of(), passed, 1L, null, modelText);
    }

    @Test
    void springResolvesPrimaryDeterministicOrderQueryServiceByInterface() {
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.registerBean(OmsPortalOrderService.class,
                    () -> org.mockito.Mockito.mock(OmsPortalOrderService.class));
            context.registerBean(com.macro.mall.portal.llm.LlmClient.class, () -> (s, u) -> "{}");
            context.register(ExistingOrderQueryService.class, LlmOrderQueryService.class);
            context.refresh();
            assertInstanceOf(ExistingOrderQueryService.class, context.getBean(OrderQueryService.class));
        }
    }
}
