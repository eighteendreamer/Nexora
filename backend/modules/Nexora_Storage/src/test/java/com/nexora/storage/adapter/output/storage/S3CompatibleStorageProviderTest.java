package com.nexora.storage.adapter.output.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * S3 适配器的可单测部分（{@code 09-test-plan.md} §九）。
 *
 * <h2>⚠️ 只测 {@code contentDisposition} —— 它是**安全关键**的一段</h2>
 * <p>其余方法都要真的连对象存储（见 §八 的未覆盖项）。
 * 而这一段<strong>不依赖任何 SDK 调用</strong>，单独测它比「起一个 mock 服务」便宜得多。
 *
 * <h2>⚠️⚠️ 它防的是**存储型 XSS**</h2>
 * <p>下载 URL 不带 {@code Content-Disposition: attachment} 时，
 * 浏览器会**内联渲染**它认识的内容类型 —— <strong>HTML / SVG 会执行脚本</strong>。
 * <p>于是「上传一个 {@code .html} 附件，把链接发给同事」= 存储型 XSS，
 * 且<strong>全程不报错</strong>（上传成功、下载 200）。
 */
class S3CompatibleStorageProviderTest {

    @Test
    @DisplayName("⚠️⚠️ 无文件名时仍然带 attachment（**绝不能**只返回空）")
    void 无文件名仍带attachment() {
        assertThat(S3CompatibleStorageProvider.contentDisposition(null)).isEqualTo("attachment");
        assertThat(S3CompatibleStorageProvider.contentDisposition("   ")).isEqualTo("attachment");
    }

    @Test
    @DisplayName("⚠️ 普通文件名：带 attachment + RFC 5987 的 filename*")
    void 普通文件名() {
        String value = S3CompatibleStorageProvider.contentDisposition("report.pdf");

        assertThat(value).startsWith("attachment;");
        assertThat(value).contains("filename*=UTF-8''report.pdf");
    }

    @Test
    @DisplayName("⚠️ 中文文件名：用 UTF-8 百分号编码（RFC 5987）")
    void 中文文件名() {
        String value = S3CompatibleStorageProvider.contentDisposition("设计文档.pdf");

        assertThat(value).startsWith("attachment;");
        // ⚠️ 不能出现原始中文 —— HTTP 头是 ASCII，原样放进去会得到乱码或截断
        assertThat(value).doesNotContain("设计文档");
        assertThat(value).contains("filename*=UTF-8''");
        assertThat(value).contains("%E8%AE%BE%E8%AE%A1");
    }

    @ParameterizedTest
    @DisplayName("⚠️⚠️ 文件名里的引号与反斜杠必须去掉（它们能截断/篡改响应头）")
    @ValueSource(
            strings = {
                "a\"b.pdf",
                "a\\b.pdf",
                "\"quoted\".pdf",
                "back\\slash\\name.pdf",
            })
    void 危险字符被去掉(String fileName) {
        String value = S3CompatibleStorageProvider.contentDisposition(fileName);

        // ⚠️ 值里**恰好**只有我们加的那一对引号（filename="..."）
        assertThat(value.chars().filter(ch -> ch == '"').count())
                .as("值里只能有我们加的那一对引号：%s", value)
                .isEqualTo(2);
        assertThat(value).doesNotContain("\\");
    }

    @Test
    @DisplayName("⚠️ 空格编码成 %20（不是 URLEncoder 的 +）")
    void 空格用百分号编码() {
        String value = S3CompatibleStorageProvider.contentDisposition("my report.pdf");

        // ⚠️ `+` 在 HTTP 头的 filename* 里不是空格，浏览器会把它当字面加号
        assertThat(value).doesNotContain("+");
        assertThat(value).contains("%20");
    }

    @Test
    @DisplayName("⚠️ 无论文件名是什么，都**必须以 attachment 开头**")
    void 始终以attachment开头() {
        for (String name : new String[] {null, "", "a.pdf", "设计.pdf", "a\";evil.html"}) {
            assertThat(S3CompatibleStorageProvider.contentDisposition(name))
                    .as("文件名 = %s", name)
                    .startsWith("attachment");
        }
    }
}
