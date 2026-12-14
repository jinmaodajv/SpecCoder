package com.lxc.speccoder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 测试基类：封装 Given-When-Then 关键字日志。
 * <p>所有测试套类必须（直接或间接）继承本类，并在测试方法中：
 * <ul>
 *   <li>Given 段：只准备前置条件，调用 {@link #given(String)} 记录日志，禁止断言；</li>
 *   <li>When 段：只执行被测动作，调用 {@link #when(String)} 记录日志，禁止断言；</li>
 *   <li>Then 段：调用 {@link #then(String)} 记录期望，随后放置全部断言。</li>
 * </ul>
 */
public abstract class BaseTest {

    protected final Logger log = LoggerFactory.getLogger(getClass());

    protected void given(String description) {
        log.info("given：{}", description);
    }

    protected void when(String description) {
        log.info("when：{}", description);
    }

    protected void then(String description) {
        log.info("then：{}", description);
    }
}
