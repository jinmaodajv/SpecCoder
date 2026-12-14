package com.lxc.speccoder.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
public class GraphExecutorConfig {

    @Bean(name = "graphExecutor", destroyMethod = "shutdown")
    public ExecutorService graphExecutor() {
        return Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "graph-executor");
            t.setDaemon(true);   // 不阻塞 JVM 退出
            return t;
        });
    }
}
