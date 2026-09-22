package com.nexora.iam.infrastructure;

import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.repository.PermissionRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * IAM 启动初始化器。
 *
 * <p>应用就绪后做两件事：
 * <ol>
 *   <li><strong>同步权限点</strong>：把 {@link IamPermissionCatalog} 的 {@code iam:*}
 *       与扫描到的其它模块 {@code @RequiresPermission} 声明一起幂等写入
 *       {@code iam_permission}；</li>
 *   <li><strong>建立平台内置角色模板</strong>（{@code tenant_id = 0}）。</li>
 * </ol>
 *
 * <p><strong>为什么扫描注解而不是让各模块手写清单</strong>：权限点的定义权在业务模块
 * （{@code 01-module-design.md} §3.3），而 {@code @RequiresPermission} 已经是模块声明
 * 权限点的唯一位置。再要求每个模块维护一份清单，等于同一事实两处维护，
 * 迟早不一致——扫描注解让「代码里写了什么权限点」与「注册表里有什么」天然对齐。
 *
 * <p>幂等：重复启动只做 upsert 与「缺则补」，不覆盖已有数据；租户对内置角色
 * 权限点的裁剪不会被重启抹掉。
 *
 * <p>失败处理：<strong>失败即快速失败（fail-fast）</strong>。权限注册表是权限判定的
 * 前置数据，若它没初始化成功，系统会表现为「谁都没有权限」——这种状态比启动失败
 * 更难排查。因此这里不做 try/catch 吞掉异常（AGENTS.md：禁止吞错、静默降级），
 * 让问题在启动时就暴露出来。
 *
 * <p><strong>执行顺序必须显式声明</strong>：本类与 {@link PlatformAdminBootstrapInitializer}
 * 都监听 {@code ApplicationReadyEvent}，而后者建立的平台管理员必须绑到一个
 * <strong>已经带好权限点</strong>的 {@code PLATFORM_ADMIN} 上。内置角色是「缺则补」，
 * 若角色先被建出来、权限点后注册，角色会永久停在没有权限点的状态——
 * 引导出来的管理员能登录却什么也做不了，且全程不报错。
 * 因此这里取最高优先级，引导器紧随其后（{@code HIGHEST_PRECEDENCE + 1}）。
 * 注解必须标在<strong>方法</strong>上：Spring 用
 * {@code ApplicationListenerMethodAdapter#resolveOrder} 解析顺序，它只看监听方法本身，
 * 标在类上不会生效（这也是最容易写错的地方）。
 */
@Component
public class IamBootstrapInitializer {

    private static final Logger log = LoggerFactory.getLogger(IamBootstrapInitializer.class);

    private final PermissionRepository permissionRepository;
    private final BuiltInRoleProvisioner builtInRoleProvisioner;
    private final ObjectProvider<RequestMappingHandlerMapping> handlerMappingProvider;

    public IamBootstrapInitializer(
            PermissionRepository permissionRepository,
            BuiltInRoleProvisioner builtInRoleProvisioner,
            // 必须按 bean 名限定：容器里有两个 RequestMappingHandlerMapping
            // （MVC 的 requestMappingHandlerMapping 与 Actuator 的
            // controllerEndpointHandlerMapping），按类型取会抛 NoUniqueBeanDefinitionException
            @Qualifier("requestMappingHandlerMapping")
                    ObjectProvider<RequestMappingHandlerMapping> handlerMappingProvider) {
        this.permissionRepository = permissionRepository;
        this.builtInRoleProvisioner = builtInRoleProvisioner;
        this.handlerMappingProvider = handlerMappingProvider;
    }

    /** 应用就绪后执行初始化；失败将中断启动。 */
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        int registered = registerPermissionPoints();
        builtInRoleProvisioner.ensurePlatformTemplates();
        // 平台模板「已存在则跳过」，若不刷新，本次发布新增的权限点永远进不去
        // PLATFORM_ADMIN——接口存在但恒为 403，且不报错（O-13）。
        // 只刷新 tenant_id = 0；租户级裁剪不受影响。
        int refreshed = builtInRoleProvisioner.refreshPlatformTemplatePermissions();
        log.info(
                "IAM 初始化完成：权限点 {} 个，内置角色模板 {} 个，模板权限刷新 {} 个",
                registered,
                IamPermissionCatalog.BUILT_IN_ROLES.size(),
                refreshed);
    }

    /**
     * 注册权限点：本模块目录 + 各模块 {@code @RequiresPermission} 声明。
     *
     * @return 注册的权限点数量
     */
    private int registerPermissionPoints() {
        Map<String, Permission> points = new LinkedHashMap<>();
        for (IamPermissionCatalog.PermissionPoint point : IamPermissionCatalog.PERMISSION_POINTS) {
            points.put(
                    point.code(),
                    Permission.of(PermissionCode.of(point.code()), point.description(), point.highRisk()));
        }
        for (String code : scanDeclaredPermissionCodes()) {
            points.computeIfAbsent(
                    code,
                    key -> Permission.of(PermissionCode.of(key), "由 " + key.split(":")[0] + " 模块声明", false));
        }
        permissionRepository.register(points.values());
        return points.size();
    }

    /**
     * 扫描所有已注册的请求处理方法，收集 {@code @RequiresPermission} 声明的权限点。
     *
     * <p>无 Web 层（如仓储集成测试用 {@code webEnvironment = NONE}）时返回空列表。
     *
     * @return 权限点编码集合
     */
    private List<String> scanDeclaredPermissionCodes() {
        RequestMappingHandlerMapping handlerMapping = handlerMappingProvider.getIfAvailable();
        if (handlerMapping == null) {
            return List.of();
        }
        Map<String, Boolean> collected = new LinkedHashMap<>();
        for (HandlerMethod handlerMethod : handlerMapping.getHandlerMethods().values()) {
            RequiresPermission annotation =
                    AnnotatedElementUtils.findMergedAnnotation(
                            handlerMethod.getMethod(), RequiresPermission.class);
            if (annotation == null) {
                annotation =
                        AnnotatedElementUtils.findMergedAnnotation(
                                handlerMethod.getBeanType(), RequiresPermission.class);
            }
            if (annotation == null) {
                continue;
            }
            for (String code : annotation.value()) {
                collected.put(code, Boolean.TRUE);
            }
        }
        return List.copyOf(collected.keySet());
    }
}
