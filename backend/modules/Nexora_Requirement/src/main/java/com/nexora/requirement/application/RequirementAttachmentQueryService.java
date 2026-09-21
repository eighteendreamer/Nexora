package com.nexora.requirement.application;

import com.nexora.core.common.response.Degradation;
import com.nexora.requirement.application.query.RequirementAttachmentView;
import com.nexora.requirement.domain.model.RequirementAttachment;
import com.nexora.requirement.domain.repository.RequirementAttachmentRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求附件读用例（列表）。
 *
 * <p>对应 {@code 04-api-contract.md} §7 的 {@code GET} 接口。写用例在
 * {@link RequirementAttachmentCommandService}。
 *
 * <p><strong>不分页</strong>：附件数有硬上限（{@code requirement.attachment.max-count}，
 * 默认 50），因此列表长度天然有界。这与评论刻意不同——评论数没有上限，
 * 必须分页。
 *
 * <p><strong>返回 {@code storageKey} 而不是下载 URL</strong>（契约 §7.1）：
 * 下载地址由对象存储（M19）的协调产生，M07 不生成 URL。前端拿到键之后
 * 自行向对象存储换取临时地址——把 URL 拼在响应里会让「存储实现」渗进本模块的契约。
 */
@Service
public class RequirementAttachmentQueryService {

    private final RequirementAccessGuard guard;
    private final RequirementAttachmentRepository attachmentRepository;

    /**
     * 构造服务。
     *
     * @param guard                需求访问守卫
     * @param attachmentRepository 附件仓储
     */
    public RequirementAttachmentQueryService(
            RequirementAccessGuard guard,
            RequirementAttachmentRepository attachmentRepository) {
        this.guard = guard;
        this.attachmentRepository = attachmentRepository;
    }

    /**
     * 需求附件列表。
     *
     * @param requirementId 需求标识
     * @return 附件列表（按创建时间升序）
     * @throws com.nexora.core.common.exception.NexoraException 项目模块不可用（503）／需求不可见（404）
     */
    @Transactional(readOnly = true)
    public List<RequirementAttachmentView> list(long requirementId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleRequirement(requirementId);
        return attachmentRepository.listByRequirement(tenantId, requirementId).stream()
                .map(RequirementAttachmentQueryService::toView)
                .toList();
    }

    /**
     * 把附件转成读模型。
     *
     * @param attachment 附件
     * @return 读模型
     */
    static RequirementAttachmentView toView(RequirementAttachment attachment) {
        return new RequirementAttachmentView(
                attachment.id(),
                attachment.fileName().value(),
                attachment.fileSize(),
                attachment.contentType(),
                attachment.storageKey().value(),
                attachment.uploadStatus().name(),
                attachment.createdAt());
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>与数据一起返回而不是只在日志里记：契约 §1.7 要求「前端必须展示降级提示」，
     * 而前端唯一的输入就是响应体。降级文案的定义在适配器里
     * （「同一规则只能有一个可信实现」），本方法只做转发。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }
}
