package com.nexora.notification.infrastructure;

import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import com.nexora.tenant.api.TenantQueryFacade;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nexora_Notification 的启动初始化器（O-59）—— 把
 * {@link NotificationBootstrapCatalog} 的预置配置<strong>按租户补齐</strong>。
 *
 * <h2>⚠️⚠️ 它修的是什么</h2>
 * <p>M12 的告警投递走 {@code sendByEvent}，而没有工作流时返回 {@code NO_WORKFLOW}、
 * <strong>什么也不发</strong>。预置清单存在之前，「告警响了但开箱不通知任何人」是
 * <strong>默认配置为空</strong>的必然结果。
 *
 * <h2>⚠️⚠️ 「缺则补」，<u>绝不覆盖</u></h2>
 * <p>预置项会出现在用户的配置列表里，用户可以改正文、改渠道、改收件人，
 * 也可以<strong>停用</strong>它（本模块的模板与工作流都只有停用、没有删除 ——
 * 历史通知要靠它们解释）。若每次启动都按代码里的常量重写一遍，
 * 这些调整会在下次重启时<strong>被静默抹掉</strong> ——
 * 而改的人根本不会想到要去查「是不是重启复原了」。
 * ⚠️ 因此「已存在」就<strong>什么都不做</strong>，包括<strong>不重新启用</strong>。
 *
 * <h2>⚠️ 为什么是启动补齐，而不是迁移里的 {@code INSERT}</h2>
 * <p>预置工作流的收件人是<strong>租户所有者</strong>，而
 * 「租户 → 所有者」是一张关联表、所有者还会变动 —— 迁移<strong>写不出来</strong>。
 * 详见 {@link NotificationBootstrapCatalog} 的类注释。
 *
 * <h2>⚠️ 为什么还要一个事件订阅者</h2>
 * <p>启动补齐只覆盖<strong>存量</strong>租户。启动之后新建的租户，
 * 在下次重启之前仍然「告警没人收到」—— 而那可能是一个月之后。
 * 因此 {@link NotificationTenantCreatedListener} 覆盖<strong>增量</strong>，
 * 两者合起来才是「开箱可用」。⚠️ 这一条<strong>原建议里没有</strong>，
 * 是实施时发现的缺口（见 {@code DECISION-RECOMMENDATIONS} 的落地记录）。
 *
 * <h2>⚠️ 失败即中断启动（与 {@code SystemBootstrapInitializer} 同一取舍）</h2>
 * <p>预置写入失败意味着库或迁移有问题 —— 那种状态<strong>比启动失败更难排查</strong>：
 * 应用正常跑着，只是某些租户的告警<strong>永远发不出去</strong>，而没人会想到去查这个。
 * <p>⚠️ <strong>唯一的例外</strong>是 M01 不可用（模块被禁用）：
 * 那时<strong>跳过并 WARN</strong>，因为「收不到告警」是降级，
 * 「整个应用起不来」是过度反应（实施文档 §4.3 的模块热插拔）。
 */
@Component
public class NotificationBootstrapInitializer {

    private static final Logger log = LoggerFactory.getLogger(NotificationBootstrapInitializer.class);

    /**
     * 每页租户数。
     *
     * <p>⚠️ 分页而不是「一次全返回」：租户数会增长，而一个启动初始化
     * <strong>不该把整张租户表读进内存</strong>（与 M01 门面方法的注释同一判据）。
     */
    private static final int TENANT_PAGE_SIZE = 200;

    /**
     * 页码上限（防御性）。
     *
     * <p>⚠️ 遍历的终止条件是「某页返回空」—— 若 M01 的分页实现坏了（永远返回非空），
     * 这里会<strong>无限循环并卡死启动</strong>。上限 = 20 万租户，
     * 到了就 ERROR 并停，而不是把进程挂住。
     */
    private static final int MAX_PAGES = 1000;

    /** 预置数据的创建人（没有「人」在操作 —— 与 IAM 引导器同一取值）。 */
    private static final String OPERATOR = "system";

    private final NotificationTemplateRepository templateRepository;
    private final NotificationWorkflowRepository workflowRepository;
    private final ObjectProvider<TenantQueryFacade> tenantFacadeProvider;

    /**
     * 构造。
     *
     * @param templateRepository 模板仓储
     * @param workflowRepository 工作流仓储
     * @param tenantFacadeProvider M01 查询门面（⚠️ {@code ObjectProvider}：
     *                             M01 被禁用时本模块仍要能启动）
     */
    public NotificationBootstrapInitializer(
            NotificationTemplateRepository templateRepository,
            NotificationWorkflowRepository workflowRepository,
            ObjectProvider<TenantQueryFacade> tenantFacadeProvider) {
        this.templateRepository = templateRepository;
        this.workflowRepository = workflowRepository;
        this.tenantFacadeProvider = tenantFacadeProvider;
    }

    /** 应用就绪后补齐预置；写入失败将中断启动。 */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        TenantQueryFacade tenantFacade = tenantFacadeProvider.getIfAvailable();
        if (tenantFacade == null) {
            log.warn("M01 租户模块不可用，跳过告警通知预置（告警将无法投递，直到模块恢复并重启）");
            return;
        }
        int tenants = 0;
        int templates = 0;
        int workflows = 0;
        for (int page = 1; page <= MAX_PAGES; page++) {
            List<Long> tenantIds = tenantFacade.listActiveTenantIds(page, TENANT_PAGE_SIZE);
            if (tenantIds.isEmpty()) {
                log.info(
                        "Notification 预置完成：租户 {} 个，模板新增 {} 个，工作流新增 {} 个",
                        tenants,
                        templates,
                        workflows);
                return;
            }
            for (Long tenantId : tenantIds) {
                List<Long> ownerUserIds = tenantFacade.listActiveOwnerUserIds(tenantId);
                int createdTemplates = ensureTemplates(tenantId);
                int createdWorkflows = ensureWorkflows(tenantId, ownerUserIds);
                templates += createdTemplates;
                workflows += createdWorkflows;
                tenants++;
            }
        }
        log.error(
                "Notification 预置在第 {} 页仍未遍历完（疑似 M01 分页实现异常），已中止；"
                        + "已处理租户 {} 个",
                MAX_PAGES,
                tenants);
    }

    /**
     * 补齐<strong>一个租户</strong>的全部预置（缺则补，已有不动）。
     *
     * <p>⚠️ <strong>它同时被启动初始化与租户创建事件复用</strong>
     * （{@link NotificationTenantCreatedListener}）—— 两条路径<strong>必须</strong>走同一份实现，
     * 否则「存量租户补齐了、新租户没有」会成为一个<strong>只在新建租户上出现</strong>的缺陷，
     * 而它在开发库上永远复现不了（开发库的租户都是「存量」）。
     *
     * @param tenantId     租户标识
     * @param ownerUserIds 该租户的生效所有者（<strong>可为空</strong>，见 {@link #ensureWorkflows}）
     * @return 新增条数（模板 + 工作流）
     */
    public int ensureForTenant(long tenantId, List<Long> ownerUserIds) {
        return ensureTemplates(tenantId) + ensureWorkflows(tenantId, ownerUserIds);
    }

    /**
     * 补齐某租户的预置模板（缺则补，已有不动）。
     *
     * @param tenantId 租户标识
     * @return 新增条数
     */
    private int ensureTemplates(long tenantId) {
        Instant now = Instant.now();
        int created = 0;
        for (NotificationBootstrapCatalog.TemplateSeed seed :
                NotificationBootstrapCatalog.TEMPLATES) {
            TemplateCode code = new TemplateCode(seed.code());
            if (templateRepository.findByCode(tenantId, code).isPresent()) {
                continue;
            }
            templateRepository.insert(
                    new NotificationTemplate(tenantId, code, seed.title(), seed.body(), OPERATOR, now));
            created++;
        }
        return created;
    }

    /**
     * 补齐某租户的预置工作流（缺则补，已有不动）。
     *
     * <h2>⚠️ 收件人为空时<u>仍然建</u></h2>
     * <p>没有所有者（数据异常）时，工作流的收件人是空列表。这看起来像
     * 「造了一条发不出去的配置」，但<strong>反过来更糟</strong>：
     * 不建的话用户界面上<strong>什么都没有</strong>，连「这里该有什么」都不知道；
     * 建出来则是一条<strong>可见的、缺收件人的</strong>记录，
     * 而 {@code sendByEvent} 对它返回 {@code RECIPIENTS_MISSING} 并 WARN ——
     * 缺失是<strong>可观察</strong>的。
     *
     * @param tenantId 租户标识
     * @param ownerUserIds 该租户的生效所有者
     * @return 新增条数
     */
    private int ensureWorkflows(long tenantId, List<Long> ownerUserIds) {
        Instant now = Instant.now();
        int created = 0;
        for (NotificationBootstrapCatalog.WorkflowSeed seed :
                NotificationBootstrapCatalog.WORKFLOWS) {
            EventCode eventCode = new EventCode(seed.eventCode());
            if (workflowRepository.findByEventCode(tenantId, eventCode).isPresent()) {
                continue;
            }
            if (ownerUserIds.isEmpty()) {
                log.warn(
                        "租户 {} 没有生效中的所有者，预置工作流 {} 的收件人为空"
                                + "（该事件的通知会返回 RECIPIENTS_MISSING，需人工补收件人）",
                        tenantId,
                        seed.eventCode());
            }
            NotificationWorkflow workflow = new NotificationWorkflow(
                    tenantId,
                    eventCode,
                    new TemplateCode(seed.templateCode()),
                    seed.channels(),
                    OPERATOR,
                    now);
            // ⚠️ 收件人**不走构造器**（NotificationWorkflow 的注释：它只由 updateRecipients 改）——
            //    这样「改模板/渠道」结构上不可能顺手清掉收件人。
            workflow.updateRecipients(ownerUserIds, OPERATOR, now);
            workflowRepository.insert(workflow);
            created++;
        }
        return created;
    }
}
