package com.lxc.speccoder.input;

import java.time.Instant;

public record UserInput(
        String content,//内容：用户输入的原始文本
        Priority priority,//优先权
        long seq,            // 同优先级 FIFO 的排序依据
        Instant timestamp //时间戳
) implements Comparable<UserInput> {

    public enum Priority {
        NOW,    // 紧急修正：立即中断当前动作
        NEXT,   // 补充信息：下一个步骤间隙注入
        LATER   // 无关想法：本轮结束后作为新一轮处理
    }

    @Override
    public int compareTo(UserInput o) {
        // 先按优先级，再按序列号（保证同优先级先进先出）
        int byPriority = Integer.compare(this.priority.ordinal(), o.priority.ordinal());
        return byPriority != 0 ? byPriority : Long.compare(this.seq, o.seq);
    }
}