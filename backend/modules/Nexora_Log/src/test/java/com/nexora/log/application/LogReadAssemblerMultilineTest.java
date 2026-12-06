package com.nexora.log.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.model.LogPath;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceKind;
import com.nexora.log.domain.service.LogCompositeParser;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * 多行堆栈合并单元测试（{@link LogReadAssembler} + {@link LogSource#normalizeMultilinePattern}）。
 */
class LogReadAssemblerMultilineTest {

    private static final Instant NOW = Instant.parse("2026-12-06T12:00:00Z");

    @Test
    @DisplayName("配置了 multilinePattern 时，将异常堆栈续行合并至前一条日志并保留首行时间戳")
    void foldsStacktraceContinuationLines() {
        LogSource source = LogSource.restore(
                10L, 1L, 2L, "app-log", SourceKind.FILE, null, new LogPath("/var/log/app.log"),
                null, 60, "^\\d{4}-\\d{2}-\\d{2}", true, 0L, "admin", NOW, "admin", NOW);
        String rawOutput = String.join("\n",
                "2026-12-06 12:00:00 ERROR NullPointerException",
                "\tat com.nexora.demo.Service.run(Service.java:42)",
                "\tat com.nexora.demo.Controller.handle(Controller.java:18)",
                "2026-12-06 12:00:01 INFO recovered",
                "");
        LogCompositeParser.SectionResult section =
                new LogCompositeParser.SectionResult(10L, 0, rawOutput, "123:456");

        LogReadAssembler assembler = new LogReadAssembler(JsonMapper.builder().build());
        LogReadAssembler.Assembly result = assembler.assemble(source, "", section, NOW);

        assertThat(result.lines()).hasSize(2);
        assertThat(result.lines().get(0).timestamp()).isEqualTo(NOW);
        assertThat(result.lines().get(0).line())
                .contains("ERROR NullPointerException")
                .contains("Service.java:42")
                .contains("Controller.java:18");
        assertThat(result.lines().get(1).line()).isEqualTo("2026-12-06 12:00:01 INFO recovered");
    }

    @Test
    @DisplayName("非法正则在 LogSource 保存前即被拒绝")
    void rejectsInvalidRegex() {
        assertThatThrownBy(() -> LogSource.normalizeMultilinePattern("[unclosed"))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("多行合并正则语法非法");
    }
}
