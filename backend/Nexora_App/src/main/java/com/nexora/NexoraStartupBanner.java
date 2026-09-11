package com.nexora;

import com.nexora.core.module.ModuleRegistry;
import java.time.Duration;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 系统启动 Banner。
 *
 * <p>监听 {@link ApplicationReadyEvent} 而非 {@code ApplicationStartedEvent}：
 * 只有就绪事件触发时 Web 服务器才真正开始监听，此时打印的端口与访问地址
 * 才是「可以访问的」，而不是配置里写的期望值（例如 {@code server.port=0} 时两者不同）。
 *
 * <p>字符画刻意只使用 ASCII 字符：Windows 中文控制台默认 GBK 代码页，
 * 制表符（U+2500 系列）与方块字符会显示为乱码。
 *
 * <p>可通过 {@code nexora.banner.enabled=false} 关闭（AGENTS.md：可配置项不硬编码）。
 */
@Component
public class NexoraStartupBanner implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(NexoraStartupBanner.class);

    /**
     * ASCII 字符画：NEXORA。
     *
     * <p>包级可见以便单元测试断言「只含 ASCII 字符」——这是防止有人日后
     * 图好看换成 Unicode 制表符导致 Windows 中文控制台乱码的回归防线。
     */
    static final String BANNER = """
             _   _   _____  __  __    ___    ____      _
            | \\ | | | ____| \\ \\/ /   / _ \\  |  _ \\    / \\
            |  \\| | |  _|    \\  /   | | | | | |_) |  / _ \\
            | |\\  | | |___   /  \\   | |_| | |  _ <  / ___ \\
            |_| \\_| |_____| /_/\\_\\   \\___/  |_| \\_\\ /_/   \\_\\
            """;

    private static final String DIVIDER = "-".repeat(66);

    /** 信息行标签的对齐宽度，中日韩字符按 2 列计算。 */
    private static final int LABEL_WIDTH = 14;

    private final Environment environment;
    private final ModuleRegistry moduleRegistry;

    public NexoraStartupBanner(Environment environment, ModuleRegistry moduleRegistry) {
        this.environment = environment;
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (!environment.getProperty("nexora.banner.enabled", Boolean.class, Boolean.TRUE)) {
            return;
        }

        String baseUrl = "http://127.0.0.1:" + resolvePort(event);
        int moduleCount = moduleRegistry.all().size();
        String duration = formatDuration(event.getTimeTaken());

        printBanner(baseUrl, moduleCount, duration);

        // 字符画不适合进日志（多行会破坏日志格式），因此另外记录一条可检索的摘要
        log.info(
                "Nexora 启动完成：profile={} port={} modules={} 耗时={}",
                resolveProfiles(),
                resolvePort(event),
                moduleCount,
                duration);
    }

    private void printBanner(String baseUrl, int moduleCount, String duration) {
        StringBuilder out = new StringBuilder(1024);
        out.append(System.lineSeparator());
        out.append(BANNER).append(System.lineSeparator());
        out.append("  企业研发与运维一体化 SaaS").append(System.lineSeparator());
        out.append(System.lineSeparator());
        out.append("  Nexora 已启动成功").append(System.lineSeparator());
        out.append("  ").append(DIVIDER).append(System.lineSeparator());

        appendRow(out, "应用名称", environment.getProperty("spring.application.name", "nexora"));
        appendRow(out, "应用版本", environment.getProperty("nexora.version", "dev"));
        appendRow(out, "Spring Boot", SpringBootVersion.getVersion());
        appendRow(out, "JDK", System.getProperty("java.version", "unknown"));
        appendRow(out, "激活配置", resolveProfiles());
        appendRow(out, "服务地址", baseUrl);
        appendRow(out, "接口文档", baseUrl + environment.getProperty(
                "springdoc.swagger-ui.path", "/swagger-ui.html"));
        appendRow(out, "健康检查", baseUrl + "/actuator/health");
        appendRow(out, "已注册模块", moduleCount + " 个");
        appendRow(out, "启动耗时", duration);

        out.append("  ").append(DIVIDER);
        System.out.println(out);
    }

    /**
     * 取 Web 服务器实际监听的端口。
     *
     * <p>Boot 4 将 {@code WebServerApplicationContext} 从 {@code org.springframework.boot.web.context}
     * 迁移到了 {@code org.springframework.boot.web.server.context}。
     *
     * @param event 就绪事件
     * @return 实际端口；非 Web 应用时回退到配置值
     */
    private String resolvePort(ApplicationReadyEvent event) {
        if (event.getApplicationContext() instanceof WebServerApplicationContext webContext) {
            return String.valueOf(webContext.getWebServer().getPort());
        }
        return environment.getProperty("server.port", "8080");
    }

    private String resolveProfiles() {
        String[] profiles = environment.getActiveProfiles();
        return profiles.length == 0 ? "default" : String.join(", ", profiles);
    }

    private String formatDuration(Duration duration) {
        if (duration == null) {
            return "未知";
        }
        long millis = duration.toMillis();
        if (millis < 1000L) {
            return millis + " ms";
        }
        return String.format(Locale.ROOT, "%.2f s", millis / 1000.0d);
    }

    private void appendRow(StringBuilder out, String label, String value) {
        out.append("  ")
                .append(padToVisualWidth(label, LABEL_WIDTH))
                .append("  ")
                .append(value)
                .append(System.lineSeparator());
    }

    /**
     * 按终端显示宽度右填充空格。
     *
     * <p>中日韩字符占两列，直接用 {@code length()} 计算会导致中文标签与英文标签对不齐。
     *
     * <p>包级可见以便单元测试直接验证对齐结果。
     *
     * @param text  待填充文本
     * @param width 目标显示宽度
     * @return 填充后的文本
     */
    static String padToVisualWidth(String text, int width) {
        int visualWidth = 0;
        for (int i = 0; i < text.length(); i++) {
            visualWidth += isFullWidth(text.charAt(i)) ? 2 : 1;
        }
        return text + " ".repeat(Math.max(1, width - visualWidth));
    }

    static boolean isFullWidth(char c) {
        return c >= 0x1100
                && (c <= 0x115F
                        || c == 0x2329
                        || c == 0x232A
                        || (c >= 0x2E80 && c <= 0xA4CF)
                        || (c >= 0xAC00 && c <= 0xD7A3)
                        || (c >= 0xF900 && c <= 0xFAFF)
                        || (c >= 0xFE30 && c <= 0xFE6F)
                        || (c >= 0xFF00 && c <= 0xFF60)
                        || (c >= 0xFFE0 && c <= 0xFFE6));
    }
}
