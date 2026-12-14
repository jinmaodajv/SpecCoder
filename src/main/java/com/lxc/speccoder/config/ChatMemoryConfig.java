package com.lxc.speccoder.config;

import com.lxc.speccoder.store.RedisChatMemoryStore;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话记忆配置：按 memoryId 隔离 + Redis 持久化，采用 MessageWindow 只保留最近若干条消息。
 */
@Slf4j
@Configuration
public class ChatMemoryConfig {

    private final RedisChatMemoryStore store;
    private final int maxMessages;

    public ChatMemoryConfig(RedisChatMemoryStore store,
                            @Value("${langchain4j.chat-memory.max-messages:20}") int maxMessages) {
        this.store = store;
        this.maxMessages = maxMessages;
    }

    @Bean
    public ChatMemoryProvider chatMemoryProvider() {
        Map<Object, ChatMemory> cache = new ConcurrentHashMap<>();
        return memoryId -> cache.computeIfAbsent(memoryId, id -> {
            log.info("[MEMORY] first load, memoryId={}", id);
            return MessageWindowChatMemory.builder()
                    .id(id)                       // 绑定会话 id
                    .chatMemoryStore(store)       // Redis 持久化
                    .maxMessages(maxMessages)     // 只保留最近 N 条消息（约最近 N/2 轮）
                    .build();
        });
    }
}
