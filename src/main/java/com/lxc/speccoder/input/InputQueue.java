package com.lxc.speccoder.input;

import java.util.List;
import java.util.concurrent.TimeUnit;

public interface InputQueue {

    /** 入队：接口调用，立即返回 */
    UserInput push(String threadId, String content, UserInput.Priority priority);

    /** 非阻塞窥视队首（不消费），无输入返回 null */
    UserInput peek(String threadId);

    /** 窥视指定优先级的队首，无匹配返回 null */
    UserInput peek(String threadId, UserInput.Priority priority);

    /** 是否存在紧急输入（供子图判断是否要抛中断） */
    boolean hasNow(String threadId);

    /** 是否存在任意待处理输入 */
    boolean hasAny(String threadId);


    int size(String threadId);

    /** 非消费地列出全部待处理输入（按优先级 + 序号排序）。 */
    List<UserInput> list(String threadId);

    /** 按序号移除某条待处理输入，成功返回 true。 */
    boolean remove(String threadId, long seq);

    /** 非阻塞消费队首，无输入返回 null */
    UserInput consume(String threadId);

    /** 阻塞消费队首，超时返回 null。适合需要"等一会儿"的节点 */
    UserInput consume(String threadId, long timeout, TimeUnit unit)
            throws InterruptedException;

    /** 一次性取走全部待处理输入（非阻塞），队空返回空列表 */
    List<UserInput> drain(String threadId);

    /** 只取走指定优先级的全部输入，其余保留 */
    List<UserInput> drain(String threadId, UserInput.Priority priority);

    /** 会话结束时清理，避免内存泄漏 */
    void clear(String threadId);
}
