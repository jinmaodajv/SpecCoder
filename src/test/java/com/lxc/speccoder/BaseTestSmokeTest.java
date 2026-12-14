package com.lxc.speccoder;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Tags;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * BaseTest 关键字日志自检（仅测试代码，不依赖任何生产实现）。
 *
 * <p>分类：功能；级别：P2；标签：#自动化 #独立 #可重复 #回归
 * <p>关联：TDD_Todolist.md §四 BaseTest 封装要求（given/when/then 标准日志）
 */
@Tags({@Tag("自动化"), @Tag("独立"), @Tag("可重复"), @Tag("回归")})
class BaseTestSmokeTest extends BaseTest {

    /** 分类：功能｜级别：P2｜标签：#自动化 #独立 #可重复 #回归 */
    @Test
    void T_gwt_keywords_logged_without_exception_W_invoke_given_when_then_G_basetest_subclass() {
        // Given：准备 BaseTest 子类实例（本测试类自身）
        given("BaseTest 子类实例已就绪（this），日志器由基类初始化");
        BaseTest instance = this;

        // When：依次调用三个 GWT 关键字日志方法
        when("依次调用 given(...) / when(...) / then(...)");
        Runnable invocation = () -> {
            instance.given("自检-前置条件");
            instance.when("自检-被测动作");
            instance.then("自检-期望结果");
        };

        // Then：三个关键字方法均正常输出日志且不抛出任何异常
        then("given/when/then 三个关键字方法均可正常执行，无异常抛出");
        assertDoesNotThrow(invocation::run);
    }
}