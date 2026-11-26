package com.macro.mall.sdc.e6;

import com.macro.mall.common.exception.ApiException;
import com.macro.mall.mapper.UmsMemberReceiveAddressMapper;
import com.macro.mall.model.UmsMember;
import com.macro.mall.model.UmsMemberReceiveAddress;
import com.macro.mall.portal.service.UmsMemberService;
import com.macro.mall.portal.service.impl.UmsMemberReceiveAddressServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * E6-03 收货地址邮编规则 —— 规格测试（把 E5-03 的变更计划落成可验证断言）。
 *
 * 规格：
 *   邮编可空；strip() 去两端空白后非空必须是六位 ASCII 数字；
 *   新增 null 原样保留、更新未传不覆盖旧值、纯空白写成 ""；
 *   只约束新写入，不迁移旧行。非法输入在任何 Mapper 写入之前抛 ApiException。
 *
 * 改前（基线 dcaa93b3）不满足：邮编被原样透传、非法值不拒绝 -> fail。
 * 改后满足：add/update 入口先 normalizePostCode 再写入 -> pass。
 */
class SDCE603Test {

    /** 全角数字 ６６１２３４，不是合法邮编。 */
    private static final String FULLWIDTH_DIGITS = "００１２３４";

    private UmsMemberReceiveAddressServiceImpl service;
    private UmsMemberReceiveAddressMapper mapper;
    private final List<UmsMemberReceiveAddress> insertedRows = new ArrayList<>();
    private final List<UmsMemberReceiveAddress> updatedRows = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new UmsMemberReceiveAddressServiceImpl();
        UmsMemberService memberService = mock(UmsMemberService.class);
        mapper = mock(UmsMemberReceiveAddressMapper.class);
        ReflectionTestUtils.setField(service, "memberService", memberService);
        ReflectionTestUtils.setField(service, "addressMapper", mapper);

        UmsMember current = new UmsMember();
        current.setId(101L);
        when(memberService.getCurrentMember()).thenReturn(current);

        insertedRows.clear();
        updatedRows.clear();
        when(mapper.insert(any())).thenAnswer(inv -> {
            insertedRows.add(inv.getArgument(0));
            return 1;
        });
        when(mapper.updateByExampleSelective(any(), any())).thenAnswer(inv -> {
            updatedRows.add(inv.getArgument(0));
            return 1;
        });
    }

    // ---------- add：新增 ----------

    @Test
    void addKeepsNullPostCode() {
        UmsMemberReceiveAddress request = address(null);
        assertEquals(1, service.add(request));
        assertEquals(1, insertedRows.size());
        assertNull(insertedRows.get(0).getPostCode());
        assertEquals(101L, insertedRows.get(0).getMemberId());
    }

    @Test
    void addKeepsSixDigitsAndLeadingZero() {
        UmsMemberReceiveAddress request = address("001234");
        assertEquals(1, service.add(request));
        assertEquals("001234", insertedRows.get(0).getPostCode());
    }

    @Test
    void addStripsSurroundingWhitespace() {
        UmsMemberReceiveAddress request = address(" 001234 ");
        assertEquals(1, service.add(request));
        assertEquals("001234", insertedRows.get(0).getPostCode());
    }

    @Test
    void addStripsIdeographicSpace() {
        UmsMemberReceiveAddress request = address("　001234　");
        assertEquals(1, service.add(request));
        assertEquals("001234", insertedRows.get(0).getPostCode());
    }

    @Test
    void addNormalizesBlankToEmpty() {
        UmsMemberReceiveAddress request = address("   ");
        assertEquals(1, service.add(request));
        assertEquals("", insertedRows.get(0).getPostCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345", "1234567", "12345a", FULLWIDTH_DIGITS})
    void invalidAddRejectsBeforeInsert(String postCode) {
        UmsMemberReceiveAddress request = address(postCode);
        ApiException error = assertThrows(ApiException.class, () -> service.add(request));
        assertEquals("邮政编码须为六位数字", error.getMessage());
        verify(mapper, never()).insert(any());
    }

    // ---------- update：更新 ----------

    @Test
    void updateLeavesNullPostCodeUntouched() {
        UmsMemberReceiveAddress request = new UmsMemberReceiveAddress();
        request.setDefaultStatus(0);
        request.setName("未传邮编");
        assertEquals(1, service.update(11L, request));
        assertEquals(1, updatedRows.size());
        assertNull(updatedRows.get(0).getPostCode());
        assertEquals("未传邮编", updatedRows.get(0).getName());
    }

    @Test
    void updateStripsSurroundingWhitespace() {
        UmsMemberReceiveAddress request = address(" 001234 ");
        request.setDefaultStatus(0);
        assertEquals(1, service.update(11L, request));
        assertEquals(1, updatedRows.size());
        assertEquals("001234", updatedRows.get(0).getPostCode());
    }

    @Test
    void updateNormalizesBlankToEmpty() {
        UmsMemberReceiveAddress request = address(" \t ");
        request.setDefaultStatus(0);
        assertEquals(1, service.update(11L, request));
        assertEquals(1, updatedRows.size());
        assertEquals("", updatedRows.get(0).getPostCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345", "1234567", "12345a", FULLWIDTH_DIGITS})
    void invalidUpdateRejectsBeforeAnyWrite(String postCode) {
        UmsMemberReceiveAddress request = address(postCode);
        request.setDefaultStatus(1); // 触发清旧默认分支：若校验晚于它会先写一次
        ApiException error = assertThrows(ApiException.class, () -> service.update(11L, request));
        assertEquals("邮政编码须为六位数字", error.getMessage());
        verify(mapper, never()).updateByExampleSelective(any(), any());
    }

    private static UmsMemberReceiveAddress address(String postCode) {
        UmsMemberReceiveAddress request = new UmsMemberReceiveAddress();
        request.setPostCode(postCode);
        return request;
    }
}
