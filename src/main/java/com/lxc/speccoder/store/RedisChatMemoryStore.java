package com.lxc.speccoder.store;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.List;

@Repository
public class RedisChatMemoryStore implements ChatMemoryStore {
//    private final ListableBeanFactory listableBeanFactory;
    @Autowired
    private StringRedisTemplate template;

    private static final Logger log = LoggerFactory.getLogger(RedisChatMemoryStore.class);

    private String preName="langchain4j:";

//    public RedisChatMemoryStore(ListableBeanFactory listableBeanFactory) {
//        this.listableBeanFactory = listableBeanFactory;
//    }

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        String aiService = MDC.get("aiServiceName"); // 业务层调用前 MDC.put
        log.info("[MEMORY] get memoryId={}, aiService={}, thread={}",
                memoryId, aiService, Thread.currentThread().getName());
        //获取会话消息
        System.out.println("获取会话消息："+preName+memoryId.toString());
        String str = template.opsForValue().get(preName+memoryId.toString());
        //把json转为List
        List<ChatMessage> list = ChatMessageDeserializer.messagesFromJson(str);
        return list;
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> list) {
        //更新会话记忆
        //1、把list中的记忆转为json格式
        String str = ChatMessageSerializer.messagesToJson(list);
        //2、把json格式记忆存入redis，并设置过期时间为1天
        template.opsForValue().set(preName+memoryId.toString(),str, Duration.ofDays(1));
    }

    @Override
    public void deleteMessages(Object memoryId) {
        template.delete(preName+memoryId.toString());
    }
}
