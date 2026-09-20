package com.nexora.project.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectName;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 项目生命周期判定与编码值对象单元测试。
 *
 * <p><strong>「归档后只读」的检查放在领域服务</strong>，所以它的用例必须覆盖
 * 「所有写路径的必经之路」这个性质：控制器上的检查会被新增写接口遗漏，
 * 领域服务的检查不会。同时验证错误语义——归档写操作是 <strong>409 而不是 403</strong>
 * （决策 D83），返回 403 会把用户引去找管理员，而问题不在权限上。
 */
class ProjectLifecyclePolicyTest {

    private static final long TENANT_ID = 1L;

    private final ProjectLifecyclePolicy policy = new ProjectLifecyclePolicy();

    private static Project activeProject() {
        return Project.create(
                TENANT_ID, 7L, new ProjectCode("NEX"), new ProjectName("Nexora 平台"),
                null, null, null, null, "1");
    }

    private static Project archivedProject() {
        return activeProject().archive("1");
    }

    @Nested
    @DisplayName("归档后只读")
    class 归档后只读 {

        @Test
        void 活跃项目可写() {
            assertThatCode(() -> policy.requireWritable(activeProject()))
                    .doesNotThrowAnyException();
        }

        @Test
        void 归档项目不可写() {
            assertThatThrownBy(() -> policy.requireWritable(archivedProject()))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_ARCHIVED));
        }

        @Test
        void 归档写操作是409而不是403() {
            // 调用者确实有权限，只是对象状态不允许。403 会让前端提示「权限不足」
            assertThat(ProjectErrorCode.PROJECT_ARCHIVED.httpStatus().value()).isEqualTo(409);
        }

        @Test
        void 归档项目读操作不受影响() {
            Project archived = archivedProject();

            assertThat(archived.isArchived()).isTrue();
            assertThat(archived.isWritable()).isFalse();
        }
    }

    @Nested
    @DisplayName("归档与恢复")
    class 归档与恢复 {

        @Test
        void 活跃项目可归档() {
            assertThatCode(() -> policy.requireArchivable(activeProject()))
                    .doesNotThrowAnyException();
            assertThat(policy.canArchive(activeProject())).isTrue();
        }

        @Test
        void 归档项目不可重复归档() {
            assertThatThrownBy(() -> policy.requireArchivable(archivedProject()))
                    .isInstanceOf(NexoraException.class);
            assertThat(policy.canArchive(archivedProject())).isFalse();
        }

        @Test
        void 归档项目可恢复() {
            assertThatCode(() -> policy.requireUnarchivable(archivedProject()))
                    .doesNotThrowAnyException();
            assertThat(policy.canUnarchive(archivedProject())).isTrue();
        }

        @Test
        void 未归档项目不可恢复() {
            assertThatThrownBy(() -> policy.requireUnarchivable(activeProject()))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_NOT_ARCHIVED));
        }

        @Test
        void 归档不改变内容只改变状态() {
            Project active = activeProject();
            Project archived = active.archive("1");

            // 决策 D25：归档不做任何数据变更（不删成员、不关迭代、不冻结里程碑）
            assertThat(archived.code()).isEqualTo(active.code());
            assertThat(archived.name()).isEqualTo(active.name());
            assertThat(archived.status()).isNotEqualTo(active.status());
        }
    }

    @Nested
    @DisplayName("乐观锁")
    class 乐观锁 {

        @Test
        void 版本一致时通过() {
            assertThatCode(() -> policy.requireVersionMatch(activeProject(), 0L))
                    .doesNotThrowAnyException();
        }

        @Test
        void 版本不一致时拒绝() {
            assertThatThrownBy(() -> policy.requireVersionMatch(activeProject(), 3L))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CONCURRENT_MODIFICATION));
        }
    }

    @Nested
    @DisplayName("项目编码值对象")
    class 项目编码值对象 {

        @Test
        void 构造时归一为去空格加大写() {
            // 「查重时忘了归一」这类错误在类型层面就消失了
            assertThat(new ProjectCode(" nex ")).isEqualTo(new ProjectCode("NEX"));
        }

        @Test
        void 合法编码通过() {
            assertThat(new ProjectCode("NEX").value()).isEqualTo("NEX");
            assertThat(new ProjectCode("A1").value()).isEqualTo("A1");
            assertThat(new ProjectCode("ABCDEFGHIJ").value()).isEqualTo("ABCDEFGHIJ");
        }

        @Test
        void 数字开头被拒绝() {
            assertThatThrownBy(() -> new ProjectCode("1NEX"))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(ex -> assertThat(((NexoraException) ex).getErrorCode())
                            .isEqualTo(ProjectErrorCode.PROJECT_CODE_INVALID));
        }

        @Test
        void 含分隔符被拒绝() {
            // 编码会被拼进 Git 分支名 / CI 变量名，含 '-' 会让同一项目在不同系统里写法不同
            assertThatThrownBy(() -> new ProjectCode("NEX-1"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 长度不足或超长被拒绝() {
            assertThatThrownBy(() -> new ProjectCode("N")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ProjectCode("ABCDEFGHIJK")).isInstanceOf(NexoraException.class);
        }

        @Test
        void 空值被拒绝() {
            assertThatThrownBy(() -> new ProjectCode(null)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ProjectCode("   ")).isInstanceOf(NexoraException.class);
        }

        @Test
        void 归一方法对null返回null() {
            assertThat(ProjectCode.normalize(null)).isNull();
        }
    }
}
