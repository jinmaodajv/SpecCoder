package com.lxc.speccoder.result;

/**
 * 命令执行结果封装。
 * isSuccess() 以退出码为唯一判据：非超时且 exitCode == 0 才算成功。
 */
public record CommandResult(int exitCode, String stdout, String stderr, boolean timedOut) {

    public boolean isSuccess() {
        return !timedOut && exitCode == 0;
    }

    public boolean isFailed() {
        return !isSuccess();
    }

    /** 便于日志排查，不参与成功判断。 */
    public String summary() {
        return "exitCode=" + exitCode + ", timedOut=" + timedOut
                + ", stdoutLen=" + stdout.length() + ", stderrLen=" + stderr.length();
    }
}
