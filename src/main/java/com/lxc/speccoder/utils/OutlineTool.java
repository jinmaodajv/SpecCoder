package com.lxc.speccoder.utils;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class OutlineTool {

    /** 最多输出到几级标题（H1–H4 通常足够变更影响分析） */
    private static final int MAX_HEADING_LEVEL = 4;
    /** 单个文件最多输出多少行大纲，防止异常文件撑爆上下文 */
    private static final int MAX_LINES_PER_FILE = 80;
    /** 跳过超过此大小的文件（大纲不需要读全文，但避免误读巨型文件） */
    private static final long MAX_FILE_SIZE_BYTES = 2 * 1024 * 1024; // 2MB

    private static final Pattern HEADING_PATTERN =
            Pattern.compile("^(#{1,6})\\s+(.+?)\\s*#*\\s*$");

    /**
     * 扫描工作目录下所有 .md 文件，返回拼接好的大纲文本。
     * 每个文件以 "文件名" 开头，后续行为 "  ## 标题"。
     */
    public static String outlineAll(Path workspaceRoot) {
        if (!Files.isDirectory(workspaceRoot)) {
            return "ERROR: 工作目录不存在或不是目录: " + workspaceRoot;
        }

        try (Stream<Path> stream = Files.walk(workspaceRoot)) {
            List<Path> mdFiles = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".md"))
                    .sorted(Comparator.comparing(p -> workspaceRoot.relativize(p).toString()))
                    .collect(Collectors.toList());

            if (mdFiles.isEmpty()) {
                return "（工作目录下没有 .md 文件）";
            }

            StringBuilder sb = new StringBuilder();
            for (Path file : mdFiles) {
                String rel = workspaceRoot.relativize(file).toString();
                sb.append(rel).append('\n');
                sb.append(outlineSingleFile(file));
                sb.append('\n');
            }
            return sb.toString().stripTrailing();
        } catch (IOException e) {
            return "ERROR: 扫描工作目录失败: " + e.getMessage();
        }
    }

    /**
     * 提取单个 Markdown 文件的标题大纲。
     * 返回缩进后的标题行，空文件或读取失败返回说明文本。
     */
    public static String outlineSingleFile(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return "  （不是有效文件）\n";
            }
            if (Files.size(file) > MAX_FILE_SIZE_BYTES) {
                return "  （文件过大，跳过大纲提取）\n";
            }

            List<String> lines = Files.readAllLines(file);
            List<String> outlineLines = new ArrayList<>();
            boolean inCodeBlock = false;

            for (String rawLine : lines) {
                String line = rawLine.stripTrailing(); // 只去尾部空白，保留缩进判断
                String trimmed = line.strip();

                // 1. 处理代码块 fence：以 ``` 或 ~~~ 开头（允许前面有少量空格）
                if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                    inCodeBlock = !inCodeBlock;
                    continue;
                }
                if (inCodeBlock) {
                    continue; // 代码块内的 # 不是标题
                }

                // 2. 识别 ATX 标题（# 后必须跟空白）
                var matcher = HEADING_PATTERN.matcher(line);
                if (!matcher.matches()) {
                    continue;
                }

                int level = matcher.group(1).length();
                if (level > MAX_HEADING_LEVEL) {
                    continue;
                }

                String text = cleanHeadingText(matcher.group(2));
                if (text.isEmpty()) {
                    continue;
                }

                // 3. 按层级缩进，便于 LLM 感知结构
                String indent = "  ".repeat(level);
                outlineLines.add(indent + "#".repeat(level) + " " + text);

                if (outlineLines.size() >= MAX_LINES_PER_FILE) {
                    outlineLines.add("  ...（大纲过长，已截断）");
                    break;
                }
            }

            if (outlineLines.isEmpty()) {
                return "  （无标题）\n";
            }
            return String.join("\n", outlineLines) + "\n";
        } catch (IOException e) {
            return "  ERROR: 读取失败: " + e.getMessage() + "\n";
        }
    }

    /**
     * 清理标题文本：去除行内代码标记、链接语法、强调标记。
     * 保留纯文本语义，避免 LLM 在大纲中看到无意义的符号。
     */
    private static String cleanHeadingText(String raw) {
        String text = raw.strip();

        // 去掉行内代码反引号
        text = text.replaceAll("`([^`]*)`", "$1");
        // 去掉图片 ![alt](url) → alt
        text = text.replaceAll("!\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        // 去掉链接 [text](url) → text
        text = text.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        // 去掉粗体/斜体标记 **text** / *text* / __text__ / _text_
        text = text.replaceAll("(\\*\\*|__)(.*?)\\1", "$2");
        text = text.replaceAll("(\\*|_)(.*?)\\1", "$2");
        // 去掉残留的反斜杠转义
        text = text.replaceAll("\\\\", "");
        // 折叠多余空白
        text = text.replaceAll("\\s+", " ").strip();

        return text;
    }
}