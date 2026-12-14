package com.lxc.speccoder;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Tags;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 二进制转十进制转换器：零值最小有效输入场景。
 *
 * <p>分类：功能；级别：P0；标签：#自动化 #独立 #可重复 #冒烟 #契约
 * <p>关联需求/契约：spec.md 三-F-01 / api.md 四-2.常规转换 / API-01
 * <p>说明：被测方法 {@code BinaryToDecimalConverter.convert(String)} 目前尚未交付，
 * 本测试类按 TDD 红灯阶段先行落盘，仅包含测试代码，不含任何生产实现。
 */
@Tags({@Tag("自动化"), @Tag("独立"), @Tag("可重复"), @Tag("冒烟"), @Tag("契约")})
class BinaryToDecimalConverterTest extends BaseTest {

    /**
     * Todolist 序号 1：G_input_single_zero_W_convert_T_return_decimal_0。
     *
     * <p>分类：功能｜级别：P0｜标签：#自动化 #独立 #可重复 #冒烟 #契约
     */
    @Test
    @DisplayName("F-01 最小有效零值：convert(\"0\") 精确返回 BigInteger 0")
    void T_return_decimal_0_W_convert_G_input_single_zero() {
        // Given：契约允许以静态方式调用 convert，输入为最小有效二进制串字面量 "0"
        given("被测方法 convert 可直接以静态方式调用，输入为最小有效二进制串 \"0\"");
        final String binary = "0";

        // When：调用 convert("0")
        when("调用 convert(\"0\")");
        BigInteger result = BinaryToDecimalConverter.convert(binary);

        // Then：返回非空、非负的 BigInteger，数值精确等于 0
        then("返回非空、非负的 BigInteger，数值精确等于 0");
        assertNotNull(result, "convert(\"0\") 的返回结果不得为 null");
        assertEquals(BigInteger.ZERO, result, "convert(\"0\") 应精确返回 BigInteger 值 0");
        assertEquals(0, result.signum(), "convert(\"0\") 的返回结果必须非负，不得为负数");
    }

    /**
     * Todolist 序号 2：G_input_single_one_W_convert_T_return_decimal_1。
     *
     * <p>分类：功能｜级别：P0｜标签：#自动化 #独立 #可重复 #冒烟 #边界
     */
    @Test
    @DisplayName("F-01 最小正有效值：convert(\"1\") 精确返回 BigInteger 1")
    void T_return_decimal_1_W_convert_G_input_single_one() {
        // Given：准备最小有效正二进制串字面量 "1"
        given("输入为最小有效二进制串 \"1\"");
        final String binary = "1";

        // When：调用 convert("1")
        when("调用 convert(\"1\")");
        BigInteger result = BinaryToDecimalConverter.convert(binary);

        // Then：返回 BigInteger 值 1
        then("返回 BigInteger 值 1");
        assertEquals(BigInteger.ONE, result, "convert(\"1\") 应精确返回 BigInteger 值 1");
    }
}
