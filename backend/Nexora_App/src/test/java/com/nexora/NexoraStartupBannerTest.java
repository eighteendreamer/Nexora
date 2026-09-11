package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 启动 Banner 测试。
 *
 * <p>Banner 本身是展示逻辑，不值得为「打印了什么」写断言；
 * 但其中两个点容易静默出错且影响可读性，因此单独覆盖：
 * 中日韩字符的显示宽度对齐、字符画必须保持纯 ASCII。
 */
class NexoraStartupBannerTest {

    @Test
    void 中文标签应按两列宽度对齐() {
        // "应用名称" 4 个全角字符 = 8 列，补到 14 列需 6 个空格
        assertThat(NexoraStartupBanner.padToVisualWidth("应用名称", 14))
                .isEqualTo("应用名称      ");
    }

    @Test
    void 英文标签应按一列宽度对齐() {
        // "Spring Boot" 11 列，补到 14 列需 3 个空格
        assertThat(NexoraStartupBanner.padToVisualWidth("Spring Boot", 14))
                .isEqualTo("Spring Boot   ");
    }

    @Test
    void 中英文混排应按各自列宽计算() {
        // 数据与 = 6 列，空格 1 列，AI = 2 列，合计 9 列，需补 5 个空格
        assertThat(NexoraStartupBanner.padToVisualWidth("数据与 AI", 14))
                .isEqualTo("数据与 AI     ");
    }

    @Test
    void 超宽标签应至少保留一个空格() {
        assertThat(NexoraStartupBanner.padToVisualWidth("非常长的标签名称已超出目标宽度", 14))
                .isEqualTo("非常长的标签名称已超出目标宽度 ");
    }

    @Test
    void 中文标签与英文标签对齐后视觉宽度应一致() {
        int chinese = visualWidth(NexoraStartupBanner.padToVisualWidth("应用名称", 14));
        int english = visualWidth(NexoraStartupBanner.padToVisualWidth("Spring Boot", 14));

        assertThat(chinese).isEqualTo(english).isEqualTo(14);
    }

    @Test
    void 字符画必须只使用ASCII字符() {
        // Windows 中文控制台默认 GBK 代码页，Unicode 制表符会显示为乱码
        assertThat(NexoraStartupBanner.BANNER.chars().allMatch(c -> c < 128))
                .as("启动字符画必须为纯 ASCII，否则中文控制台会乱码")
                .isTrue();
    }

    @Test
    void 全角字符判定应覆盖中日韩与全角标点() {
        assertThat(NexoraStartupBanner.isFullWidth('应')).isTrue();
        assertThat(NexoraStartupBanner.isFullWidth('，')).isTrue();
        assertThat(NexoraStartupBanner.isFullWidth('A')).isFalse();
        assertThat(NexoraStartupBanner.isFullWidth('-')).isFalse();
    }

    private static int visualWidth(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += NexoraStartupBanner.isFullWidth(text.charAt(i)) ? 2 : 1;
        }
        return width;
    }
}
