package com.nexora;

import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * 集成测试共享基类。
 *
 * <p>集中承载 {@code @SpringBootTest} + {@code @ActiveProfiles("integration")} +
 * {@code @Tag("integration")}，避免两个集成测试类重复上述注解，也避免「同一规则两套实现」。
 * {@link Tag} 会被子类继承，因此 {@code -Dgroups=integration} 能正确过滤出所有集成用例。
 *
 * <p>{@link Import} 引入 {@link TestcontainersConfiguration}：{@code @TestConfiguration}
 * 不会被组件扫描自动发现，必须显式导入，否则容器不会启动、数据源回退到
 * {@code application-integration.yml} 的本地库地址（这正是上一轮失败的根因）。
 *
 * <p>子类各自保留差异化注解：
 * <ul>
 *   <li>{@code TenantApiIntegrationTest} 额外加 {@code @AutoConfigureMockMvc} 注入 MockMvc；</li>
 *   <li>{@code TenantRepositoryIntegrationTest} 额外加 {@code @SpringBootTest(webEnvironment = NONE)}
 *       跳过 Web 层、专注仓储。</li>
 * </ul>
 *
 * <p>二者原有的 {@code @Transactional}（每个用例在事务中执行并回滚）继续保留在子类上。
 */
@SpringBootTest
@ActiveProfiles("integration")
@Import(TestcontainersConfiguration.class)
@Tag("integration")
public abstract class AbstractIntegrationTest {
}
