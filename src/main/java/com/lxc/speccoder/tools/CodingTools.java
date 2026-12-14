package com.lxc.speccoder.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 编码助手工具集。所有工具均返回字符串（错误信息也是字符串，让 LLM 可以读取并自我纠正）。
 *
 * <p>设计原则：
 * <ol>
 *   <li>所有文件操作限制在工作目录内；</li>
 *   <li>命令执行带超时、黑名单与 Unix 命令提示；</li>
 *   <li>所有输出有长度上限（头尾智能截断），防止撑爆上下文；</li>
 *   <li>超长行、大文件、大输出均有独立上限，避免 OOM。</li>
 * </ol>
 */
@Component
public class CodingTools {

    private static final Logger log = LoggerFactory.getLogger(CodingTools.class);

    // ===== 通用大小限制 =====
    private static final int MAX_RETURN_CHARS = 12000;         // 单次工具返回值上限
    private static final int MAX_LINE_LENGTH = 500;            // 单行输出上限（readFile/grep）
    private static final int MAX_LIST_ENTRIES = 200;           // listDir 条目上限
    private static final int MAX_SEARCH_HITS = 100;            // searchFiles 命中上限
    private static final int MAX_GREP_HITS = 200;              // grep 命中上限
    private static final long MAX_READ_FILE_SIZE = 2L * 1024 * 1024;  // 2MB
    private static final long MAX_WRITE_FILE_SIZE = 5L * 1024 * 1024; // 5MB（字符数）
    private static final long MAX_GREP_FILE_SIZE = 512 * 1024;        // grep 单文件上限

    // ===== executeCommand 相关 =====
    private static final int DEFAULT_TIMEOUT_SEC = 60;
    private static final int MAX_TIMEOUT_SEC = 300;
    private static final int HEAD_CAPTURE_BYTES = 1024 * 1024;
    private static final int TAIL_CAPTURE_BYTES = 1024 * 1024;
    private static final int MAX_CMD_LOG_CHARS = 200;
    /** executeCommand 输出最多保留的行数（只保留末尾，避免全量 stdout 进入上下文）。 */
    private static final int COMMAND_OUTPUT_TAIL_LINES = 50;

    private static final Map<String, String> UNIX_CMD_HINTS = Map.of(
            "tail", "Windows 不支持 `tail`，请改用 `more +N file` 或 PowerShell `Get-Content file -Tail N`",
            "head", "Windows 不支持 `head`，请改用 PowerShell `Get-Content file -Head N`",
            "grep", "Windows 不支持 `grep`，请改用 `findstr /n \"pattern\" file`",
            "cat",  "Windows 不支持 `cat`，请改用 `type file`",
            "wc",   "Windows 不支持 `wc`，请改用 `find /c /v \"\" file`"
    );

    private static final Set<String> SKIP_DIRS = Set.of(
            ".git", "target", "node_modules", ".idea", "build", "dist", "out", ".venv", "venv", "__pycache__");

    private static final List<Pattern> BLOCKLIST = List.of(
            Pattern.compile("(?i)\\bformat\\s+[a-z]:"),
            Pattern.compile("(?i)\\b(diskpart|shutdown|fsutil|bcdedit)\\b"),
            Pattern.compile("(?i)\\breg\\s+(delete|add)\\b"),
            Pattern.compile("(?i)\\b(rmdir|rd)\\s+/s\\b"),
            Pattern.compile("(?i)\\bdel\\s+/[sq]\\b"),
            Pattern.compile("(?i)\\bdel\\s+.*/[sq]\\b"),
            Pattern.compile("(?i)\\brm\\s+-r?f\\b"),
            Pattern.compile("(?i)\\bgit\\s+push\\s+.*(--force|-f)\\b"),
            Pattern.compile("(?i)\\bgit\\s+reset\\s+--hard\\b"),
            Pattern.compile("(?i)\\bgit\\s+clean\\s+-[fd]+x?\\b"),
            Pattern.compile("(?i)\\btaskkill\\s+/f\\s+/im\\s+(explorer|winlogon|csrss|svchost|services|lsass|smss)\\b"),
            Pattern.compile("(?i)\\b(icacls|cacls|takeown)\\b"),
            Pattern.compile("(?i)\\bwmic\\s+.*\\b(delete|format)\\b"),
            Pattern.compile("(?i)\\bcertutil\\s+-decode\\b"),
            Pattern.compile("(?i)\\bpowershell\\b.*\\b-enc(odedcommand)?\\b"),
            Pattern.compile("(?i)\\bsc\\s+delete\\b"),
            Pattern.compile("(?i)\\bnet\\s+(user|share|stop)\\b"),
            Pattern.compile("(?i)\\b(assoc|ftype)\\s"));

    private final Path workspaceRoot;
    private final int commandTimeoutSeconds;

    public CodingTools(
            @Value("${coding-assistant.workspace-root:.}") String workspaceRoot,
            @Value("${coding-assistant.command-timeout-seconds:60}") int commandTimeoutSeconds) {
        this.workspaceRoot = Path.of(System.getProperty("user.dir"))
                .resolve(workspaceRoot).toAbsolutePath().normalize();
        this.commandTimeoutSeconds = commandTimeoutSeconds;
        try {
            Files.createDirectories(this.workspaceRoot);
        } catch (IOException e) {
            log.warn("无法创建工作目录 {}: {}", this.workspaceRoot, e.getMessage());
        }
        log.info("编码助手工作目录: {}", this.workspaceRoot);
    }

    public Path getWorkspaceRoot() {
        return workspaceRoot;
    }

    // ==================== 工具 ====================

    @Tool("列出目录内容。path: 相对于工作目录的路径（默认工作目录本身）。返回条目名、类型和大小，目录以 [DIR] 标记。")
    public String listDir(@P("目录路径（默认 '.' ，即工作目录本身）") String path) {
        try {
            if (path == null || path.isBlank()) path = ".";
            Path dir = checkInsideWorkspace(path);
            if (!Files.exists(dir)) return "ERROR: 目录不存在: " + path;
            if (!Files.isDirectory(dir)) return "ERROR: 不是目录: " + path;
            List<String> out = new ArrayList<>();
            out.add("目录: " + rel(dir) + (dir.equals(workspaceRoot) ? " (工作目录)" : ""));
            int total;
            try (var stream = Files.list(dir)) {
                List<Path> entries = stream
                        .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()))
                        .collect(Collectors.toList());
                total = entries.size();
                int count = 0;
                for (Path p : entries) {
                    if (count++ >= MAX_LIST_ENTRIES) {
                        out.add("... (条目过多，共 " + total + " 项，仅显示前 " + MAX_LIST_ENTRIES + " 个)");
                        break;
                    }
                    String name = p.getFileName().toString();
                    if (Files.isDirectory(p)) {
                        out.add("[DIR]  " + name);
                    } else {
                        String size;
                        try {
                            size = String.format("%8d", Files.size(p));
                        } catch (IOException e) {
                            size = "     ???";
                        }
                        out.add(size + "  " + name);
                    }
                }
            }
            if (total <= MAX_LIST_ENTRIES) out.add("(共 " + total + " 项)");
            return truncate(String.join("\n", out), MAX_RETURN_CHARS);
        } catch (Exception e) {
            return "ERROR: listDir 失败: " + e.getMessage();
        }
    }

    @Tool("读取文本文件（带行号）。path: 文件路径; offset: 起始行号，从1开始; limit: 读取行数。返回带行号的内容，便于后续 editFile 精确替换。大文件请分段读取，不要一次读完整。")
    public String readFile(
            @P("文件路径") String path,
            @P("起始行号（默认 1）") Integer offset,
            @P("读取行数（默认 200）") Integer limit) {
        try {
            int off = (offset == null || offset < 1) ? 1 : offset;
            int lim = (limit == null || limit < 1) ? 200 : limit;
            Path file = checkInsideWorkspace(path);
            if (!Files.exists(file)) return "ERROR: 文件不存在: " + path;
            if (Files.isDirectory(file)) return "ERROR: 这是目录，请用 listDir: " + path;
            long size = Files.size(file);
            if (size > MAX_READ_FILE_SIZE) {
                return "ERROR: 文件过大(" + size + " 字节，超过 " + (MAX_READ_FILE_SIZE / 1024 / 1024)
                        + "MB 限制)，请用 grep 定位后分段读取。";
            }
            DecodedText dt = decode(Files.readAllBytes(file));
            String[] lines = dt.text().split("\\r?\\n", -1);
            int from = off - 1;
            if (from >= lines.length) return "ERROR: offset " + off + " 超出文件总行数 " + lines.length;
            int to = Math.min(lines.length, from + Math.max(1, lim));
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("文件: %s (%d 行, %s 编码)%n", rel(file), lines.length, dt.charset().displayName()));
            for (int i = from; i < to; i++) {
                String line = lines[i];
                if (line.length() > MAX_LINE_LENGTH) {
                    line = line.substring(0, MAX_LINE_LENGTH)
                            + "...[+" + (line.length() - MAX_LINE_LENGTH) + "字符]";
                }
                sb.append(String.format("%5d| %s%n", i + 1, line));
            }
            if (to < lines.length) {
                sb.append("... (已显示第 ").append(from + 1).append("-").append(to)
                        .append(" 行 / 共 ").append(lines.length).append(" 行，可用 offset 继续读取)");
            }
            return truncate(sb.toString(), MAX_RETURN_CHARS);
        } catch (Exception e) {
            return "ERROR: readFile 失败: " + e.getMessage();
        }
    }

    @Tool("创建或覆盖写入文件。path: 相对于工作目录的路径; content: 完整文件内容。父目录不存在会自动创建。")
    public String writeFile(String path, String content) {
        try {
            String body = content == null ? "" : content;
            if (body.length() > MAX_WRITE_FILE_SIZE) {
                return "ERROR: 内容过大(" + body.length() + " 字符，超过 " + (MAX_WRITE_FILE_SIZE / 1024 / 1024)
                        + "MB 限制)";
            }
            Path file = checkInsideWorkspace(path);
            if (Files.isDirectory(file)) return "ERROR: 目标是已存在的目录: " + path;
            Files.createDirectories(file.getParent());
            boolean existed = Files.exists(file);
            if (existed) {
                try {
                    String old = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                    if (old.equals(body)) {
                        return "OK: 内容无变化，跳过写入: " + rel(file) + " (" + Files.size(file) + " 字节)";
                    }
                } catch (IOException ignored) {
                }
            }
            Files.writeString(file, body, StandardCharsets.UTF_8);
            int lineCount = body.isEmpty() ? 0 : body.split("\n", -1).length;
            return "OK: 已" + (existed ? "覆盖" : "创建") + " " + rel(file)
                    + " (" + Files.size(file) + " 字节, " + lineCount + " 行)";
        } catch (Exception e) {
            return "ERROR: writeFile 失败: " + e.getMessage();
        }
    }

    @Tool("对文件做精准替换（推荐）。path: 文件路径; oldText: 要被替换的原文，必须与文件内容逐字符一致（含缩进），且在文件中唯一; newText: 替换后的内容。匹配失败时请先 readFile 重新读取再重试。")
    public String editFile(String path, String oldText, String newText) {
        try {
            if (oldText == null || oldText.isEmpty()) {
                return "ERROR: oldText 不能为空（用于定位替换位置）";
            }
            if (oldText.equals(newText)) {
                return "ERROR: oldText 与 newText 相同，无需替换";
            }
            Path file = checkInsideWorkspace(path);
            if (!Files.exists(file)) return "ERROR: 文件不存在: " + path;
            if (Files.isDirectory(file)) return "ERROR: 这是目录，不能编辑: " + path;
            DecodedText dt = decode(Files.readAllBytes(file));
            String text = dt.text();
            String normFile = text.replace("\r\n", "\n");
            String normOld = oldText.replace("\r\n", "\n");
            String normNew = newText == null ? "" : newText.replace("\r\n", "\n");
            int count = countOccurrences(normFile, normOld);
            if (count == 0) {
                return "ERROR: 未找到 oldText（文件可能已被修改，或空白/换行不一致）。文件共 "
                        + normFile.split("\n", -1).length + " 行，请 readFile 重新读取后重试。";
            }
            if (count > 1) {
                return "ERROR: oldText 在文件中出现了 " + count + " 次，请补充更多上下文使其唯一。";
            }
            int idx = normFile.indexOf(normOld);
            String updated = normFile.substring(0, idx) + normNew + normFile.substring(idx + normOld.length());
            String finalText = text.contains("\r\n") ? updated.replace("\n", "\r\n") : updated;
            Files.write(file, finalText.getBytes(dt.charset()));
            int line = countOccurrences(normFile.substring(0, idx), "\n") + 1;
            return "OK: 已替换 " + rel(file) + " 第 " + line + " 行处的唯一匹配 ("
                    + normOld.length() + " → " + normNew.length() + " 字符)。如修改未达预期，请 readFile 确认。";
        } catch (Exception e) {
            return "ERROR: editFile 失败: " + e.getMessage();
        }
    }

    @Tool("按 glob 模式搜索文件（如 **/*.java、src/**/*Test*）。返回相对工作目录的路径列表，自动跳过 .git/target/node_modules 等目录。")
    public String searchFiles(String globPattern) {
        try {
            if (globPattern == null || globPattern.isBlank()) return "ERROR: globPattern 不能为空";
            String pat = globPattern.replace('/', File.separatorChar).replace('\\', File.separatorChar);
            PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + pat);
            List<String> hits = new ArrayList<>();
            long[] total = {0};
            Files.walkFileTree(workspaceRoot, EnumSet.noneOf(FileVisitOption.class), 15, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (!dir.equals(workspaceRoot) && SKIP_DIRS.contains(dir.getFileName().toString())) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (matcher.matches(file) || matcher.matches(workspaceRoot.relativize(file))) {
                        total[0]++;
                        if (hits.size() < MAX_SEARCH_HITS) hits.add(rel(file));
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
            if (hits.isEmpty()) return "未找到匹配 \"" + globPattern + "\" 的文件";
            StringBuilder sb = new StringBuilder("匹配 " + total[0] + " 个文件");
            if (total[0] > hits.size()) sb.append("（仅显示前 ").append(hits.size()).append(" 个）");
            sb.append(":\n");
            hits.forEach(h -> sb.append(h).append('\n'));
            return truncate(sb.toString(), MAX_RETURN_CHARS);
        } catch (Exception e) {
            return "ERROR: searchFiles 失败: " + e.getMessage();
        }
    }

    @Tool("在文件内容中搜索关键字。keyword: 搜索关键词; underPath: 限定搜索的目录（默认整个工作目录）。自动跳过 .git/target/node_modules 等目录与二进制文件，返回 \"文件:行号: 内容\" 列表。")
    public String grep(String keyword, @P("限定搜索目录（默认 '.' ，即整个工作目录）") String underPath) {
        try {
            if (keyword == null || keyword.isBlank()) return "ERROR: keyword 不能为空";
            if (underPath == null || underPath.isBlank()) underPath = ".";
            Path base = checkInsideWorkspace(underPath);
            if (!Files.isDirectory(base)) return "ERROR: 不是目录: " + underPath;
            List<String> hits = new ArrayList<>();
            final long maxFileSize = MAX_GREP_FILE_SIZE;
            final int maxLineLen = MAX_LINE_LENGTH;
            Files.walkFileTree(base, EnumSet.noneOf(FileVisitOption.class), 15, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (!dir.equals(base) && SKIP_DIRS.contains(dir.getFileName().toString())) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (hits.size() >= MAX_GREP_HITS) return FileVisitResult.TERMINATE;
                    try {
                        if (Files.size(file) > maxFileSize) return FileVisitResult.CONTINUE;
                        byte[] bytes = Files.readAllBytes(file);
                        // 二进制检测：包含 NUL 字节直接跳过
                        for (byte b : bytes) {
                            if (b == 0) return FileVisitResult.CONTINUE;
                        }
                        DecodedText dt = decode(bytes);
                        String[] lines = dt.text().split("\\r?\\n", -1);
                        for (int i = 0; i < lines.length; i++) {
                            if (lines[i].contains(keyword)) {
                                String line = lines[i].trim();
                                if (line.length() > maxLineLen) {
                                    line = line.substring(0, maxLineLen) + "...";
                                }
                                hits.add(rel(file) + ":" + (i + 1) + ": " + line);
                                if (hits.size() >= MAX_GREP_HITS) return FileVisitResult.TERMINATE;
                            }
                        }
                    } catch (Exception ignored) {
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
            if (hits.isEmpty()) return "未找到包含 \"" + keyword + "\" 的内容";
            StringBuilder sb = new StringBuilder("匹配 " + hits.size() + " 处:\n");
            hits.forEach(h -> sb.append(h).append('\n'));
            return truncate(sb.toString(), MAX_RETURN_CHARS);
        } catch (Exception e) {
            return "ERROR: grep 失败: " + e.getMessage();
        }
    }

    @Tool("""
            在工作目录中执行 Windows 命令（通过 cmd.exe /c）。
            ⚠️ 环境是 Windows cmd：
            - 不支持 `| tail`、`| head`、`grep`、`wc`、`cat` 等 Unix 命令；
            - 等价替代：findstr（替代 grep）、type（替代 cat）、more +N（跳行）、dir /s /b（替代 find）；
            - 支持 `&&`、`&`、`|`，但只能接 Windows 命令。
            command: 要执行的命令，如 `mvn test-compile -DskipTests`、`type pom.xml`、`dir /s /b src`
            timeoutSeconds: 超时秒数，默认 60，范围 1~300；mvn/npm/gradle 构建建议 120~300
            返回：command 回显、exitCode、耗时、输出（智能截断：保留头尾 + 关键错误行，单次最多 4000 字符）。
            """)
    public String executeCommand(
            @P("要执行的 Windows 命令") String command,
            @P("超时秒数，默认 60，范围 1~300") Integer timeoutSeconds) {

        String cmd = command == null ? "" : command.trim();
        if (cmd.isEmpty()) {
            return "result: ERROR\nmessage: 命令为空";
        }

        // 1) 安全拦截
        for (Pattern p : BLOCKLIST) {
            if (p.matcher(cmd).find()) {
                log.warn("[tool] executeCommand BLOCKED: {}", truncate(cmd, MAX_CMD_LOG_CHARS));
                return "command: " + cmd
                        + "\nresult: BLOCKED\nmessage: 命令被安全策略拦截（潜在破坏性操作）。"
                        + "如确需执行，请告知用户手动在终端运行。";
            }
        }

        // 2) Unix 命令提示（提前拦截，避免无谓试错）
        String unixHint = detectUnixCommand(cmd);
        if (unixHint != null) {
            log.info("[tool] executeCommand UNIX_HINT: {}", truncate(cmd, MAX_CMD_LOG_CHARS));
            return "command: " + cmd
                    + "\nresult: ERROR (命令不兼容)\nmessage: " + unixHint;
        }

        int timeout = (timeoutSeconds == null || timeoutSeconds <= 0)
                ? (commandTimeoutSeconds > 0 ? commandTimeoutSeconds : DEFAULT_TIMEOUT_SEC)
                : Math.min(timeoutSeconds, MAX_TIMEOUT_SEC);

        long t0 = System.currentTimeMillis();
        try {
            ProcessBuilder pb = new ProcessBuilder("cmd.exe", "/c", cmd);
            pb.directory(workspaceRoot.toFile());
            pb.redirectErrorStream(true);
            Process process = pb.start();

            CaptureResult cap = captureOutput(process, timeout);
            long ms = System.currentTimeMillis() - t0;

            int code;
            try {
                code = process.exitValue();
            } catch (IllegalThreadStateException e) {
                code = -1;
            }

            log.info("[tool] executeCommand 完成: {} exitCode={} 耗时{}ms ({}B{})",
                    truncate(cmd, MAX_CMD_LOG_CHARS), code, ms,
                    cap.totalBytes, cap.truncated ? ", truncated" : "");

            StringBuilder sb = new StringBuilder();
            sb.append("command: ").append(cmd).append('\n');
            sb.append("exitCode: ").append(code)
                    .append(code == 0 ? " (成功)" : " (失败)")
                    .append(", elapsed: ").append(ms).append("ms");
            if (cap.timeout) sb.append(" [TIMEOUT >").append(timeout).append("s, killed]");
            if (cap.truncated) sb.append(" [output truncated from ").append(cap.totalBytes).append("B]");
            sb.append("\n--- output（最后 ").append(COMMAND_OUTPUT_TAIL_LINES).append(" 行）---\n");
            sb.append(tailLines(cap.text, COMMAND_OUTPUT_TAIL_LINES));
            return sb.toString();
        } catch (Exception e) {
            log.error("[tool] executeCommand ERROR: {}", truncate(cmd, MAX_CMD_LOG_CHARS), e);
            return "command: " + cmd
                    + "\nresult: ERROR (启动失败)\nmessage: " + e.getMessage();
        }
    }

    // ==================== executeCommand 辅助 ====================

    private CaptureResult captureOutput(Process process, int timeoutSec) throws Exception {
        HeadTailAccumulator acc = new HeadTailAccumulator(HEAD_CAPTURE_BYTES, TAIL_CAPTURE_BYTES);
        Thread reader = new Thread(() -> {
            try (var in = process.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    acc.write(buf, 0, n);
                }
            } catch (IOException ignored) {
            }
        }, "cmd-reader-" + process.pid());
        reader.setDaemon(true);
        reader.start();

        boolean finished = process.waitFor(timeoutSec, TimeUnit.SECONDS);
        if (!finished) {
            killProcessTree(process);
            process.waitFor(2, TimeUnit.SECONDS);
            reader.join(3000);
            DecodedText dt = decode(acc.toByteArray());
            return new CaptureResult(dt.text, acc.totalBytes(), acc.isTruncated(), true);
        }
        reader.join(5000);
        DecodedText dt = decode(acc.toByteArray());
        return new CaptureResult(dt.text, acc.totalBytes(), acc.isTruncated(), false);
    }

    /** Windows 上杀进程树：cmd.exe 的子进程（mvn/java/node）一并杀掉 */
    private static void killProcessTree(Process p) {
        try {
            new ProcessBuilder("taskkill", "/F", "/T", "/PID", String.valueOf(p.pid()))
                    .redirectErrorStream(true)
                    .start()
                    .waitFor(3, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            p.destroyForcibly();
        }
    }

    /** 头部 + 尾部双缓冲，中间丢弃；总量有上限，避免 OOM */
    private static class HeadTailAccumulator {
        private final int headMax;
        private final int tailMax;
        private final ByteArrayOutputStream head = new ByteArrayOutputStream();
        private final LinkedList<byte[]> tailChunks = new LinkedList<>();
        private long total = 0;
        private long tailBytes = 0;

        HeadTailAccumulator(int headMax, int tailMax) {
            this.headMax = headMax;
            this.tailMax = tailMax;
        }

        synchronized void write(byte[] b, int off, int len) {
            if (len <= 0) return;
            total += len;
            if (head.size() < headMax) {
                int toHead = Math.min(len, headMax - head.size());
                head.write(b, off, toHead);
                off += toHead;
                len -= toHead;
            }
            if (len > 0) {
                tailChunks.addLast(Arrays.copyOfRange(b, off, off + len));
                tailBytes += len;
                while (tailBytes > tailMax && !tailChunks.isEmpty()) {
                    byte[] first = tailChunks.removeFirst();
                    tailBytes -= first.length;
                }
            }
        }

        synchronized byte[] toByteArray() {
            ByteArrayOutputStream out = new ByteArrayOutputStream(head.size() + (int) tailBytes);
            try {
                head.writeTo(out);
                for (byte[] c : tailChunks) out.write(c);
            } catch (IOException ignored) {
            }
            return out.toByteArray();
        }

        synchronized long totalBytes() { return total; }
        synchronized boolean isTruncated() { return total > (long) headMax + tailMax; }
    }

    // ==================== 通用辅助 ====================

    /** 解析路径并校验必须位于工作目录内 */
    private Path checkInsideWorkspace(String path) {
        Path p = Path.of(path);
        Path resolved = (p.isAbsolute() ? p : workspaceRoot.resolve(p)).toAbsolutePath().normalize();
        String r = resolved.toString().toLowerCase();
        String root = workspaceRoot.toString().toLowerCase();
        boolean inside = r.equals(root) || r.startsWith(root + "\\") || r.startsWith(root + "/");
        if (!inside) {
            throw new IllegalArgumentException("路径超出工作目录: " + path + " (工作目录=" + workspaceRoot + ")");
        }
        return resolved;
    }

    /** 相对工作目录的展示路径 */
    private String rel(Path p) {
        try {
            Path r = workspaceRoot.relativize(p.toAbsolutePath().normalize());
            String s = r.toString();
            return s.isEmpty() ? "." : s;
        } catch (Exception e) {
            return p.toString();
        }
    }

    private static int countOccurrences(String text, String needle) {
        if (needle.isEmpty()) return 0;
        int count = 0, idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }

    /** 头部 + 尾部截断，避免丢失关键错误（BUILD FAILURE / Caused by 常在中间/头部） */
    private static String truncate(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        int headLen = max * 70 / 100;
        int tailLen = max - headLen;
        return s.substring(0, headLen)
                + "\n...(中间省略 " + (s.length() - headLen - tailLen) + " 字符)...\n"
                + s.substring(s.length() - tailLen);
    }

    /** 命令输出专用：只保留最后 maxLines 行，避免把全量 stdout 塞进上下文。 */
    static String tailLines(String text, int maxLines) {
        if (text == null || text.isEmpty()) return "";
        String[] lines = text.split("\\r?\\n", -1);
        if (lines.length <= maxLines) {
            return text;
        }
        int from = lines.length - maxLines;
        return "...（输出共 " + lines.length + " 行，仅显示最后 " + maxLines + " 行）\n"
                + String.join("\n", Arrays.copyOfRange(lines, from, lines.length));
    }

    private static String detectUnixCommand(String cmd) {
        for (String part : cmd.split("[|&]")) {
            String t = part.trim();
            if (t.isEmpty()) continue;
            String first = t.split("\\s+")[0].toLowerCase();
            int slash = first.lastIndexOf('/');
            if (slash >= 0) first = first.substring(slash + 1);
            String hint = UNIX_CMD_HINTS.get(first);
            if (hint != null) return hint;
        }
        return null;
    }

    private record DecodedText(String text, Charset charset) {
    }

    private static class CaptureResult {
        final String text;
        final long totalBytes;
        final boolean truncated;
        final boolean timeout;

        CaptureResult(String text, long totalBytes, boolean truncated, boolean timeout) {
            this.text = text;
            this.totalBytes = totalBytes;
            this.truncated = truncated;
            this.timeout = timeout;
        }
    }

    /** 尝试严格 UTF-8 解码，失败则回退 GBK，再失败回退 ISO-8859-1 */
    private static DecodedText decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return new DecodedText("", StandardCharsets.UTF_8);
        }
        try {
            var decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            return new DecodedText(decoder.decode(ByteBuffer.wrap(bytes)).toString(), StandardCharsets.UTF_8);
        } catch (CharacterCodingException ignored) {
        }
        try {
            Charset gbk = Charset.forName("GBK");
            return new DecodedText(gbk.decode(ByteBuffer.wrap(bytes)).toString(), gbk);
        } catch (Exception ignored) {
        }
        return new DecodedText(new String(bytes, StandardCharsets.ISO_8859_1), StandardCharsets.ISO_8859_1);
    }
}