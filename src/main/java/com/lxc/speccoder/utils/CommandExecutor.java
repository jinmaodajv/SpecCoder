package com.lxc.speccoder.utils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import com.lxc.speccoder.result.CommandResult;

/**
 * 命令执行工具类。
 * 成功判断标准：进程正常结束（未超时）且 exitCode == 0。
 */
public  class CommandExecutor {

    private static final Charset CHARSET = StandardCharsets.UTF_8;
    private static final Duration DEFAULT_TIMEOUT = Duration.ofMinutes(5);
    private static final long STREAM_DRAIN_TIMEOUT_SECONDS = 5;

    private CommandExecutor() {
    }

    public static CommandResult run(List<String> command)
            throws IOException, InterruptedException {
        return run(command, null, DEFAULT_TIMEOUT, Map.of());
    }

    public static CommandResult run(List<String> command, Path workDir)
            throws IOException, InterruptedException {
        return run(command, workDir, DEFAULT_TIMEOUT, Map.of());
    }

    public static CommandResult run(List<String> command, Path workDir, Duration timeout)
            throws IOException, InterruptedException {
        return run(command, workDir, timeout, Map.of());
    }

    /**
     * 执行命令并返回结果。
     *
     * @param command  命令及参数，例如 List.of("pytest", "-q")
     * @param workDir  工作目录，null 表示继承当前进程
     * @param timeout  超时时间，超时将强制销毁进程
     * @param extraEnv 追加的环境变量，null 或空表示不追加
     */
    public static CommandResult run(List<String> command,
                                    Path workDir,
                                    Duration timeout,
                                    Map<String, String> extraEnv)
            throws IOException, InterruptedException {

        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command must not be empty");
        }
        if (timeout == null || timeout.isNegative() || timeout.isZero()) {
            timeout = DEFAULT_TIMEOUT;
        }

        ProcessBuilder pb = new ProcessBuilder(command).redirectErrorStream(false);
        if (workDir != null) {
            pb.directory(workDir.toFile());
        }
        if (extraEnv != null && !extraEnv.isEmpty()) {
            pb.environment().putAll(extraEnv);
        }

        Process process = pb.start();

        // 关键：必须在 waitFor 之前异步读取 stdout/stderr，
        // 否则子进程输出填满 OS 缓冲区后会阻塞，导致 waitFor 永久卡死。
        CompletableFuture<String> stdoutFuture =
                CompletableFuture.supplyAsync(() -> readStream(process.getInputStream()));
        CompletableFuture<String> stderrFuture =
                CompletableFuture.supplyAsync(() -> readStream(process.getErrorStream()));

        boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);

        if (!finished) {
            process.destroyForcibly();
            process.waitFor(STREAM_DRAIN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return new CommandResult(-1,
                    safeJoin(stdoutFuture),
                    safeJoin(stderrFuture),
                    true);
        }

        return new CommandResult(
                process.exitValue(),
                stdoutFuture.join(),
                stderrFuture.join(),
                false);
    }

    private static String readStream(InputStream in) {
        try (in) {
            return new String(in.readAllBytes(), CHARSET);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String safeJoin(CompletableFuture<String> future) {
        try {
            return future.get(STREAM_DRAIN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            return "";
        }
    }
}