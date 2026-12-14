package com.lxc.speccoder;

import java.math.BigInteger;

/**
 * 二进制字符串转十进制整数转换器（无状态）。
 *
 * <p>契约：{@code public static BigInteger convert(String binary)}，
 * 成功返回非空、非负、精确相等的 {@link BigInteger}；失败路径（null、空串、非法字符等）
 * 由后续用例驱动实现，本类当前仅满足已交付用例的契约。
 */
public final class BinaryToDecimalConverter {

    /** 相邻二进制位之间的位移量：每读入一位，已有结果左移 1 位即等价于乘以 2。 */
    private static final int SHIFT_PER_DIGIT = 1;

    /** 字符 {@code '0'} 的码值，用于把数字字符还原为对应的位值。 */
    private static final char DIGIT_ORIGIN = '0';

    private BinaryToDecimalConverter() {
        // 工具类，禁止实例化
    }

    /**
     * 将仅含 {@code 0}/{@code 1} 的二进制字符串转换为等值的十进制整数（按位累积）。
     *
     * @param binary 二进制字符串，如 {@code "0"}
     * @return 非空、非负且与输入等值的 {@link BigInteger}
     */
    public static BigInteger convert(String binary) {
        BigInteger result = BigInteger.ZERO;
        for (int index = 0; index < binary.length(); index++) {
            result = result.shiftLeft(SHIFT_PER_DIGIT).add(BigInteger.valueOf(bitValueOf(binary.charAt(index))));
        }
        return result;
    }

    /**
     * 取单个二进制字符的位值（{@code '0'} → 0，{@code '1'} → 1）。
     *
     * @param digit 待取值字符
     * @return 该字符对应的位值
     */
    private static int bitValueOf(char digit) {
        return digit - DIGIT_ORIGIN;
    }
}
