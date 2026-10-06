package com.nexora.resource.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 值对象的单测（{@code 09-test-plan.md} 用例 51–80）。
 *
 * <h2>⚠️ 本文件最重要的一组：{@link DockerName} 的白名单</h2>
 * <p>它是<strong>命令注入防护的唯一实现</strong> —— 四个名称值对象都委托给它。
 * <p>⚠️ 若白名单写松了，<strong>不会有任何报错</strong>：
 * 只会在「有人用了一个带空格的容器名」时，
 * {@code docker stop a b} <strong>停掉两个容器</strong>。
 */
class ResourceValueObjectTest {

    @Nested
    @DisplayName("DockerName 白名单（命令注入防护）")
    class DockerNameTest {

        @Test
        @DisplayName("合法名通过（含 Docker 常见的 - _ . 与数字开头）")
        void 合法名通过() {
            assertThat(DockerName.require("web-1", "容器名")).isEqualTo("web-1");
            assertThat(DockerName.require("redis_cache", "容器名")).isEqualTo("redis_cache");
            assertThat(DockerName.require("app.v2", "容器名")).isEqualTo("app.v2");
            assertThat(DockerName.require("1panel", "容器名")).isEqualTo("1panel");
            // 首尾空白被去掉（复制粘贴常带）
            assertThat(DockerName.require("  web-1  ", "容器名")).isEqualTo("web-1");
        }

        @Test
        @DisplayName("⚠️⚠️ 含空格的容器名被拒 —— 否则 `docker stop a b` 会停掉两个容器")
        void 含空格被拒() {
            assertThatThrownBy(() -> DockerName.require("a b", "容器名"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("含不允许的字符");
        }

        @Test
        @DisplayName("⚠️⚠️ 含 shell 元字符的容器名被拒（$ ; ` | & > < 换行）")
        void 含shell元字符被拒() {
            for (String evil : new String[]{
                    "a;rm -rf /", "a$(whoami)", "a`id`", "a|cat", "a&&b", "a>b", "a<b", "a\nb"}) {
                assertThatThrownBy(() -> DockerName.require(evil, "容器名"))
                        .as("应当拒绝：%s", evil)
                        .isInstanceOf(NexoraException.class);
            }
        }

        @Test
        @DisplayName("以 - 开头被拒（会被 docker 当成选项）")
        void 以连字符开头被拒() {
            assertThatThrownBy(() -> DockerName.require("-web", "容器名"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("空 / 空白 / null 被拒")
        void 空值被拒() {
            assertThatThrownBy(() -> DockerName.require(null, "容器名"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> DockerName.require("   ", "容器名"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("长度边界：255 通过、256 被拒")
        void 长度边界() {
            assertThat(DockerName.require("a".repeat(255), "容器名")).hasSize(255);
            assertThatThrownBy(() -> DockerName.require("a".repeat(256), "容器名"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ isSafe 与 require **共用同一个正则**（答案必须一致）")
        void isSafe与require一致() {
            for (String candidate : new String[]{"web-1", "a b", "a;b", "-x", "", "ok.name"}) {
                boolean safe = DockerName.isSafe(candidate);
                boolean accepted;
                try {
                    DockerName.require(candidate, "容器名");
                    accepted = true;
                } catch (NexoraException ex) {
                    accepted = false;
                }
                assertThat(safe)
                        .as("isSafe 与 require 对 %s 的结论必须一致", candidate)
                        .isEqualTo(accepted);
            }
        }
    }

    @Nested
    @DisplayName("ContainerId（自然键）")
    class ContainerIdTest {

        /** 一个真实的 64 位 id（本机实测）。 */
        private static final String FULL =
                "e09812135a097e18c1272b9d41b3cd2e836f7aab11698e5c211b64b0dc36bd6d";

        @Test
        @DisplayName("64 位十六进制通过；大写被归一成小写")
        void 合法id通过() {
            assertThat(new ContainerId(FULL).value()).isEqualTo(FULL);
            assertThat(new ContainerId(FULL.toUpperCase(java.util.Locale.ROOT)).value())
                    .isEqualTo(FULL);
        }

        @Test
        @DisplayName("⚠️⚠️ **12 位被拒** —— 那是没加 --no-trunc 的截断值，不保证唯一")
        void 十二位被拒() {
            String truncated = FULL.substring(0, 12);
            assertThat(truncated).hasSize(12);
            assertThatThrownBy(() -> new ContainerId(truncated))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("--no-trunc");
        }

        @Test
        @DisplayName("非十六进制字符被拒")
        void 非十六进制被拒() {
            assertThatThrownBy(() -> new ContainerId("g".repeat(64)))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("ImageId 与 ImageRef（不能混用）")
    class ImageIdTest {

        private static final String FULL =
                "sha256:ac461fb352abc50da10a51c7d02462e9c05488f11f53f14b3ad79a8145f638a0";

        @Test
        @DisplayName("带 sha256: 前缀的通过")
        void 带前缀通过() {
            assertThat(new ImageId(FULL).value()).isEqualTo(FULL);
        }

        @Test
        @DisplayName("⚠️ 缺 sha256: 前缀被拒（那是 ImageRef，不是 ImageId）")
        void 缺前缀被拒() {
            assertThatThrownBy(() -> new ImageId(FULL.substring(7)))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("sha256:");
        }

        @Test
        @DisplayName("⚠️ ImageRef **不**做白名单 —— registry:5000/app:v1 必须通过")
        void 镜像引用允许冒号与斜杠() {
            assertThat(new ImageRef("registry.example.com:5000/app:v1").value())
                    .isEqualTo("registry.example.com:5000/app:v1");
            assertThat(new ImageRef("eighteenyear/bigdata-pytorch:2.6.1").value())
                    .isEqualTo("eighteenyear/bigdata-pytorch:2.6.1");
        }
    }

    @Nested
    @DisplayName("NginxServerName（刻意宽松）")
    class NginxServerNameTest {

        @Test
        @DisplayName("⚠️⚠️ 通配符与正则**必须通过** —— 用容器名的白名单会误拒它们")
        void 常见写法必须通过() {
            assertThat(new NginxServerName("*.example.com").value()).isEqualTo("*.example.com");
            assertThat(new NginxServerName("~^www\\d+\\.").value()).isEqualTo("~^www\\d+\\.");
            assertThat(new NginxServerName("_").value()).isEqualTo("_");
            assertThat(new NginxServerName("app.example.com").value()).isEqualTo("app.example.com");
        }

        @Test
        @DisplayName("空被拒")
        void 空被拒() {
            assertThatThrownBy(() -> new NginxServerName("  "))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("ContainerState")
    class ContainerStateTest {

        @Test
        @DisplayName("7 个已知取值都能解析")
        void 已知取值() {
            assertThat(ContainerState.fromCode("running")).contains(ContainerState.RUNNING);
            assertThat(ContainerState.fromCode("EXITED")).contains(ContainerState.EXITED);
            assertThat(ContainerState.fromCode(" created ")).contains(ContainerState.CREATED);
            assertThat(ContainerState.fromCode("paused")).contains(ContainerState.PAUSED);
            assertThat(ContainerState.fromCode("restarting")).contains(ContainerState.RESTARTING);
            assertThat(ContainerState.fromCode("dead")).contains(ContainerState.DEAD);
            assertThat(ContainerState.fromCode("removing")).contains(ContainerState.REMOVING);
        }

        @Test
        @DisplayName("⚠️ 不认识的取值返回空 Optional（**不抛错** —— 一个陌生状态不该毁掉整轮发现）")
        void 不认识的取值不抛错() {
            assertThat(ContainerState.fromCode("brand-new-state")).isEmpty();
            assertThat(ContainerState.fromCode(null)).isEmpty();
            assertThat(ContainerState.fromCode("")).isEmpty();
        }

        @Test
        @DisplayName("⚠️ 只有 RUNNING 算「在跑」—— RESTARTING 与 PAUSED **不算**")
        void 只有running算在跑() {
            assertThat(ContainerState.RUNNING.isRunning()).isTrue();
            assertThat(ContainerState.RESTARTING.isRunning())
                    .as("重启中此刻没有在提供服务")
                    .isFalse();
            assertThat(ContainerState.PAUSED.isRunning()).as("进程被冻结").isFalse();
            assertThat(ContainerState.EXITED.isRunning()).isFalse();
        }
    }

    @Nested
    @DisplayName("ApplicationKey（应用身份）")
    class ApplicationKeyTest {

        @Test
        @DisplayName("两种形态都能构造，且 namePart 正确")
        void 两种形态() {
            ApplicationKey compose = ApplicationKey.ofCompose("dify");
            assertThat(compose.value()).isEqualTo("compose:dify");
            assertThat(compose.isCompose()).isTrue();
            assertThat(compose.namePart()).isEqualTo("dify");

            ApplicationKey container = ApplicationKey.ofContainer("redis-cache");
            assertThat(container.value()).isEqualTo("container:redis-cache");
            assertThat(container.isCompose()).isFalse();
            assertThat(container.namePart()).isEqualTo("redis-cache");
        }

        @Test
        @DisplayName("⚠️ 缺前缀被拒")
        void 缺前缀被拒() {
            assertThatThrownBy(() -> new ApplicationKey("dify"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("compose:");
        }

        @Test
        @DisplayName("⚠️ 名字部分仍走 Docker 白名单（它会进命令）")
        void 名字部分走白名单() {
            assertThatThrownBy(() -> new ApplicationKey("compose:a b"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> ApplicationKey.ofContainer("a;rm -rf /"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("parse 对坏值返回空而不是抛错（供仓储重建用）")
        void parse不抛错() {
            assertThat(ApplicationKey.parse("compose:dify")).isPresent();
            assertThat(ApplicationKey.parse("garbage")).isEmpty();
            assertThat(ApplicationKey.parse(null)).isEmpty();
        }
    }
}
