package com.nexora.iam;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.nexora.iam.infrastructure.PlatformAdminBootstrapInitializer;
import java.util.List;
import org.slf4j.LoggerFactory;

/**
 * 平台管理员引导的日志捕获夹具。
 *
 * <p>引导把「随机生成的初始密码」<strong>只</strong>输出到日志——那是它唯一的交付渠道。
 * 因此要验证这条链路（生成的密码确实能用、配置提供的密码确实没被打印），
 * 只能从日志里读。两个引导测试类都需要这套操作，集中在这里而不是各写一份：
 * 日志器的挂载/卸载一旦漏掉卸载，会跨用例串日志，表现为「另一个用例看到了本次的密码」，
 * 这种失败极难定位。
 *
 * <p>按需挂载而非用 {@code OutputCaptureExtension}：那个捕获的是整个用例（含上下文启动）的
 * 输出，而上下文启动时引导<strong>本身就会跑一次</strong>，断言会被启动日志污染。
 */
final class PlatformAdminBootstrapLogs {

    /** 一次性密码在日志中的行首标记，与引导器的输出格式成对出现。 */
    private static final String PASSWORD_LINE_PREFIX = "  初始密码：";

    private PlatformAdminBootstrapLogs() {
    }

    /**
     * 开始捕获引导器日志。
     *
     * @return 捕获器，须在 {@code finally} 中交给 {@link #stop}
     */
    static ListAppender<ILoggingEvent> start() {
        Logger logger = (Logger) LoggerFactory.getLogger(PlatformAdminBootstrapInitializer.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    /**
     * 停止捕获。
     *
     * @param appender 捕获器
     */
    static void stop(ListAppender<ILoggingEvent> appender) {
        Logger logger = (Logger) LoggerFactory.getLogger(PlatformAdminBootstrapInitializer.class);
        logger.detachAppender(appender);
        appender.stop();
    }

    /**
     * 取出捕获到的日志文本。
     *
     * @param appender 捕获器
     * @return 每条日志的格式化文本
     */
    static List<String> messages(ListAppender<ILoggingEvent> appender) {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    /**
     * 从日志中解析一次性初始密码。
     *
     * @param appender 捕获器
     * @return 日志中打印的密码
     * @throws AssertionError 日志里没有一次性密码（说明走的是配置提供的密码，或引导未执行）
     */
    static String oneTimePassword(ListAppender<ILoggingEvent> appender) {
        return messages(appender).stream()
                .flatMap(message -> message.lines().toList().stream())
                .filter(line -> line.startsWith(PASSWORD_LINE_PREFIX))
                .map(line -> line.substring(PASSWORD_LINE_PREFIX.length()).trim())
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "日志中未找到一次性初始密码，实际日志：" + messages(appender)));
    }
}
