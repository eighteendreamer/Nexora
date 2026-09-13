package com.nexora.organization.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.organization.domain.event.EmployeeDepartmentChangedEvent;
import com.nexora.organization.domain.event.EmployeeTeamChangedEvent;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 员工归属关系聚合测试。
 *
 * <p>关系聚合的规则很薄，但有两处值得固化：
 * <ol>
 *   <li>「清除主部门」刻意<strong>不</strong>发事件——派生动作不应污染事件流；</li>
 *   <li>「移除」事件由应用服务在删除成功后直接构造——关系行已不存在，
 *       聚合无法自己发事件。</li>
 * </ol>
 */
class EmployeeAffiliationTest {

    private static final long TENANT_ID = 1L;
    private static final long ORG_ID = 100L;
    private static final String OPERATOR = "tester";

    @Nested
    @DisplayName("员工-部门关系")
    class 员工部门关系 {

        private static EmployeeDepartment 新建关系(boolean primary) {
            return EmployeeDepartment.create(
                    TENANT_ID,
                    ORG_ID,
                    50L,
                    20L,
                    primary,
                    LocalDate.of(2026, 1, 1),
                    OPERATOR);
        }

        @Test
        void 创建后主部门标记与加入日期应正确() {
            EmployeeDepartment relation = 新建关系(true);

            assertThat(relation.isPrimary()).isTrue();
            assertThat(relation.getJoinedAt()).isEqualTo(LocalDate.of(2026, 1, 1));
            assertThat(relation.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeDepartmentChangedEvent.class)
                    .extracting(event -> ((EmployeeDepartmentChangedEvent) event).action())
                    .isEqualTo(RelationChangeAction.ADD);
        }

        @Test
        void 非主部门创建时标记为false() {
            assertThat(新建关系(false).isPrimary()).isFalse();
        }

        @Test
        void 设为主部门应产生SET_PRIMARY事件() {
            EmployeeDepartment relation = 新建关系(false);
            relation.pullDomainEvents();

            relation.markPrimary(OPERATOR);

            assertThat(relation.isPrimary()).isTrue();
            assertThat(relation.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeDepartmentChangedEvent.class)
                    .extracting(event -> ((EmployeeDepartmentChangedEvent) event).action())
                    .isEqualTo(RelationChangeAction.SET_PRIMARY);
        }

        @Test
        void 已是主部门时重复设置不产生事件() {
            EmployeeDepartment relation = 新建关系(true);
            relation.pullDomainEvents();

            relation.markPrimary(OPERATOR);

            assertThat(relation.peekDomainEvents()).isEmpty();
        }

        @Test
        void 清除主部门应改值但不产生事件() {
            EmployeeDepartment relation = 新建关系(true);
            relation.pullDomainEvents();

            relation.clearPrimary(OPERATOR);

            assertThat(relation.isPrimary()).isFalse();
            assertThat(relation.peekDomainEvents()).isEmpty();
        }

        @Test
        void 移除事件应标记为REMOVE() {
            assertThat(新建关系(true).removedEvent().action())
                    .isEqualTo(RelationChangeAction.REMOVE);
        }
    }

    @Nested
    @DisplayName("员工-团队关系")
    class 员工团队关系 {

        private static EmployeeTeam 新建关系() {
            return EmployeeTeam.create(
                    TENANT_ID,
                    ORG_ID,
                    50L,
                    30L,
                    "负责人",
                    LocalDate.of(2026, 1, 1),
                    OPERATOR);
        }

        @Test
        void 创建后角色与加入日期应正确() {
            EmployeeTeam relation = 新建关系();

            assertThat(relation.getTeamRole()).isEqualTo("负责人");
            assertThat(relation.getJoinedAt()).isEqualTo(LocalDate.of(2026, 1, 1));
            assertThat(relation.peekDomainEvents())
                    .first()
                    .isInstanceOf(EmployeeTeamChangedEvent.class)
                    .extracting(event -> ((EmployeeTeamChangedEvent) event).action())
                    .isEqualTo(RelationChangeAction.ADD);
        }

        @Test
        void 变更角色应更新值() {
            EmployeeTeam relation = 新建关系();
            relation.pullDomainEvents();

            relation.changeTeamRole("组员", OPERATOR);

            assertThat(relation.getTeamRole()).isEqualTo("组员");
        }

        @Test
        void 移除事件应标记为REMOVE() {
            assertThat(新建关系().removedEvent().action())
                    .isEqualTo(RelationChangeAction.REMOVE);
        }
    }
}
