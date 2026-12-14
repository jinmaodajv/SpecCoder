package com.lxc.speccoder.config;

import com.lxc.speccoder.input.InMemoryInputQueue;
import com.lxc.speccoder.input.InputQueue;
import com.lxc.speccoder.input.RedisInputQueue;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 输入队列装配：按 {@code input-queue.type} 选择实现（redis / memory），
 * 只实例化其中一个，避免 {@code InMemoryInputQueue} 与 {@code RedisInputQueue}
 * 同时作为 @Component 造成按类型注入的歧义。
 */
@Configuration
public class InputQueueConfig {

    @Bean
    @ConditionalOnProperty(name = "input-queue.type", havingValue = "redis", matchIfMissing = true)
    public InputQueue redisInputQueue(StringRedisTemplate redisTemplate) {
        return new RedisInputQueue(redisTemplate);
    }

    @Bean
    @ConditionalOnProperty(name = "input-queue.type", havingValue = "memory")
    public InputQueue memoryInputQueue() {
        return new InMemoryInputQueue();
    }
}
