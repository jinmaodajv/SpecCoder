package com.lxc.speccoder.demo;

import com.lxc.speccoder.result.CommandResult;
import com.lxc.speccoder.utils.CommandExecutor;

import java.time.Duration;
import java.util.List;

/**
 * 命令执行工具的手动演示入口（非生产代码）。
 */
public class Demo {
    public static void main(String[] args) throws Exception {
        CommandResult result = CommandExecutor.run(
                List.of(
                        "cmd.exe",
                        "/c",
                        "mvn test -Dtest=CalculatorAdditionTest#T_return_max_int_W_call_add_G_result_at_int_max"),
                null,
                Duration.ofMinutes(3));

        System.out.println(result.summary());

        if (result.isSuccess()) {
            System.out.println("执行成功，可进入下一阶段");
        } else if (result.timedOut()) {
            System.out.println("执行超时，需排查是否死循环或资源不足");
        } else {
            System.out.println("执行失败，exitCode=" + result.exitCode());
            System.err.println(result.stderr());
        }
    }
}
