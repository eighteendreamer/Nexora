package com.nexora.iam.infrastructure;

import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * 平台管理员引导：让一套全新部署的系统<strong>可以通过产品自己的接口登进去</strong>。
 *
 * <p>对应 {@code docs/OPEN-DECISIONS.md} O-17。问题是这样出现的：建账号要
 * {@code iam:user:manage}、建租户要平台权限，两者都要求「先有一个已登录用户」；
 * 而迁移脚本没有种子数据、{@code AuthController} 没有自助注册、
 * {@link IamBootstrapInitializer} 只建权限点与角色模板——于是全新环境无人可登。
 *
 * <p>与 {@link IamBootstrapInitializer} 同一时机（{@code ApplicationReadyEvent}），
 * 并<strong>显式声明紧随其后</strong>（{@code HIGHEST_PRECEDENCE + 1}）。顺序不能靠
 * 组件扫描或 bean 名的偶然顺序：引导要把管理员绑到 {@code PLATFORM_ADMIN} 上，
 * 而该角色是「缺则补」建出来的——若角色先建、权限点后注册，角色会永久停在
 * 没有权限点的状态，引导出来的管理员能登录却什么也做不了，且不报错。
 * <p>顺序一旦被破坏，这里会在角色缺失时直接失败（见 {@link PlatformAdminProvisioner}），
 * 而不是静默地建出一个空权限管理员。{@code @Order} 必须标在<strong>监听方法</strong>上：
 * Spring 的 {@code ApplicationListenerMethodAdapter#resolveOrder} 只看方法，
 * 标在类上不会生效。
 *
 * <h2>触发条件：仅当系统里一个用户都没有</h2>
 * <p>判断依据是<strong>全库账号总数</strong>（{@link UserRepository#countAll()}），不是
 * 「平台租户下有没有用户」。这是幂等的关键：已有任何用户的环境启动多少次都不会重复创建，
 * 更不会覆盖已有管理员的密码——密码只在「本次真的新建了账号」时才由运维处置。
 *
 * <h2>并发安全：唯一约束兜底</h2>
 * <p>多实例同时启动时，两个进程可能都在对方提交之前读到「用户表为空」，于是都去建管理员。
 * 只靠上面那次计数无法排除这种情况（计数与写入不在同一个原子操作里），因此
 * <strong>由数据库唯一约束 {@code uk_iam_user_username (tenant_id, username)} 兜底</strong>：
 * 至多一个进程的插入会成功，另一个抛 {@link DataIntegrityViolationException}。
 * 本类捕获它并转为「跳过」——对第二个实例来说，这与「启动时发现已有用户」是同一件事。
 *
 * <p><strong>为什么捕获点必须在事务之外</strong>：冲突发生在
 * {@link PlatformAdminProvisioner#provision} 的事务里，Spring 会把该事务标记为
 * rollback-only；若在同一事务内捕获并继续，提交时会抛 {@code UnexpectedRollbackException}，
 * 表现为「启动失败但没有任何约束错误」。因此本方法刻意<strong>不加</strong>
 * {@code @Transactional}，让冲突跨过事务边界再被捕获。
 *
 * <p>之所以不引入分布式锁/咨询锁：引导是<strong>每个全新环境一次</strong>的事件，
 * 而唯一约束是这条不变式已经存在、且必须存在的守卫（登录名在租户内唯一）。
 * 为了一个一次性场景再加一把锁，等于给每次启动都增加一处可能卡住的等待。
 *
 * <h2>密码来源与凭据纪律</h2>
 * <p>优先级：
 * <ol>
 *   <li>配置项 {@code nexora.iam.bootstrap.admin-password}
 *       （环境变量 {@code NEXORA_IAM_BOOTSTRAP_ADMIN_PASSWORD} 可直接注入）；</li>
 *   <li>未配置时生成 {@value BootstrapPasswordGenerator#LENGTH} 位高强度随机密码，
 *       并<strong>一次性</strong>输出到 {@code WARN} 日志，提示运维立即记录并修改。</li>
 * </ol>
 *
 * <p><strong>绝不硬编码默认密码</strong>（{@code admin/admin}、{@code 123456} 之类）：
 * 那等于给所有未配置的部署发同一把钥匙，且不会有任何告警。
 *
 * <p>配置提供的密码同样要过 {@code PasswordPolicy}（长度与字符构成），
 * 不满足时启动<strong>直接失败</strong>而不是悄悄换一个随机密码——
 * 否则运维会以为自己在用配置的密码，实际拿到的是日志里那个。
 *
 * <p><strong>配置提供的密码不进日志</strong>：日志只说明「已使用配置提供的密码」。
 * 这与生成密码的处理看似矛盾，实则不然——生成密码没有别的交付渠道（不打印就没人知道），
 * 属于 AGENTS.md「Secrets 禁止明文进入日志」的一处<strong>显式且一次性</strong>的例外；
 * 而配置提供的密码另有渠道（环境变量 / 配置中心），再打印一遍只是把泄露面从
 * 配置系统扩大到日志系统，且日志会被收集与长期留存。
 *
 * <p>密码创建后不写入任何持久化位置：库里只有散列（由 {@code UserCommandService} 负责），
 * 不写文件、不进审计、不进领域事件。
 */
@Component
public class PlatformAdminBootstrapInitializer {

    private static final Logger log =
            LoggerFactory.getLogger(PlatformAdminBootstrapInitializer.class);

    /** 配置项名，仅在日志中用于指路，不涉及取值。 */
    private static final String PASSWORD_PROPERTY = "nexora.iam.bootstrap.admin-password";

    private final UserRepository userRepository;
    private final PlatformAdminProvisioner provisioner;
    private final String adminUsername;
    private final String configuredPassword;

    /**
     * 构造引导器。
     *
     * @param userRepository     用户仓储（仅用于「是否已有用户」的判断）
     * @param provisioner        平台管理员供给器
     * @param adminUsername      首个平台管理员的登录名
     * @param configuredPassword 配置提供的初始密码，未配置时为空串
     */
    public PlatformAdminBootstrapInitializer(
            UserRepository userRepository,
            PlatformAdminProvisioner provisioner,
            @Value("${nexora.iam.bootstrap.admin-username:admin}") String adminUsername,
            @Value("${nexora.iam.bootstrap.admin-password:}") String configuredPassword) {
        this.userRepository = userRepository;
        this.provisioner = provisioner;
        this.adminUsername = adminUsername;
        this.configuredPassword = configuredPassword;
    }

    /** 应用就绪后执行引导。 */
    @Order(Ordered.HIGHEST_PRECEDENCE + 1)
    @EventListener(ApplicationReadyEvent.class)
    public void initialize() {
        long existingUsers = userRepository.countAll();
        if (existingUsers > 0) {
            log.info(
                    "平台管理员引导：系统内已存在 {} 个用户，跳过引导（不会创建账号，也不会改动任何密码）",
                    existingUsers);
            return;
        }

        String username = adminUsername == null || adminUsername.isBlank()
                ? "admin"
                : adminUsername.trim();
        ResolvedPassword password = resolvePassword();

        User admin;
        try {
            admin = provisioner.provision(username, password.value());
        } catch (DataIntegrityViolationException conflict) {
            // 并发兜底：另一个实例已抢先建立管理员。只记异常类型，不记异常内容——
            // 这条路径的日志会被留存，而异常消息来自驱动，无法保证不含语句细节
            log.warn(
                    "平台管理员引导：与其它实例并发写入冲突（{}），按「已引导」跳过，不覆盖已有账号",
                    conflict.getClass().getSimpleName());
            return;
        }

        log.info(
                "平台管理员引导完成：username={} userId={} 角色={} 租户={}",
                username,
                admin.getId(),
                PlatformAdminProvisioner.PLATFORM_ADMIN_ROLE_CODE,
                Role.PLATFORM_TENANT_ID);
        if (password.fromConfiguration()) {
            log.info(
                    "平台管理员引导：已使用配置提供的密码（配置项 {}），密码值不写入日志",
                    PASSWORD_PROPERTY);
        } else {
            // 唯一一次明文输出：不打印则无人知道这个密码，运维将无法首次登录
            log.warn(
                    "平台管理员引导：已生成一次性初始密码，仅本次输出，请立即记录并在首次登录后修改\n"
                            + "  登录名：{}\n"
                            + "  初始密码：{}\n"
                            + "  租户标识：{}（平台保留租户，登录时用请求头 X-Tenant-Id 指定）",
                    username,
                    password.value(),
                    Role.PLATFORM_TENANT_ID);
        }
    }

    /**
     * 解析初始密码：优先配置，其次生成。
     *
     * @return 密码与「是否来自配置」
     */
    private ResolvedPassword resolvePassword() {
        if (configuredPassword != null && !configuredPassword.isBlank()) {
            return new ResolvedPassword(configuredPassword, true);
        }
        return new ResolvedPassword(BootstrapPasswordGenerator.generate(), false);
    }

    /**
     * 初始密码及其来源。
     *
     * @param value             明文密码
     * @param fromConfiguration 来自配置返回 {@code true}，随机生成返回 {@code false}
     */
    private record ResolvedPassword(String value, boolean fromConfiguration) {
    }
}
