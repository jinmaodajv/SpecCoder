package com.lxc.speccoder.tools;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CodingToolsTest {

    @Test
    void null输入返回空串() {
        assertEquals("", CodingTools.tailLines(null, 50));
    }

    @Test
    void 空串返回空串() {
        assertEquals("", CodingTools.tailLines("", 50));
    }

    @Test
    void 行数不超过上限时原样返回() {
        String text = "a\nb\nc";
        assertEquals(text, CodingTools.tailLines(text, 50));
    }

    @Test
    void 行数等于上限时原样返回() {
        String text = "1\n2\n3";
        assertEquals(text, CodingTools.tailLines(text, 3));
    }

    @Test
    void 超过上限时只保留最后N行并加提示头() {
        String text = "1\n2\n3\n4\n5\n6\n7\n8\n9\n10";
        String result = CodingTools.tailLines(text, 3);
        assertEquals("...（输出共 10 行，仅显示最后 3 行）\n8\n9\n10", result);
    }

    @Test
    void 只保留最后一行() {
        String text = "1\n2\n3\n4\n5";
        String result = CodingTools.tailLines(text, 1);
        assertEquals("...（输出共 5 行，仅显示最后 1 行）\n5", result);
    }

    @Test
    void 支持CRLF换行() {
        String text = "1\r\n2\r\n3\r\n4\r\n5";
        String result = CodingTools.tailLines(text, 2);
        assertEquals("...（输出共 5 行，仅显示最后 2 行）\n4\n5", result);
    }

    @Test
    void 末尾带换行符也能正确处理() {
        String text = "1\n2\n3\n4\n5\n";
        // split 带 -1 会保留末尾空元素，共 6 行
        String result = CodingTools.tailLines(text, 2);
        assertEquals("...（输出共 6 行，仅显示最后 2 行）\n5\n", result);
    }
}
