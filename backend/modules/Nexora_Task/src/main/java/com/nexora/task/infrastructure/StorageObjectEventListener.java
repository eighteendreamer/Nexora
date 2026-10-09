package com.nexora.task.infrastructure;

import com.nexora.storage.domain.event.StorageObjectFailedEvent;
import com.nexora.storage.domain.event.StorageObjectVerifiedEvent;
import com.nexora.task.domain.model.UploadStatus;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * M19 对象存储事件的订阅者：把「上传是否成功」这件事<strong>由服务端的事实</strong>写回附件。
 *
 * <h2>⚠️ 它关掉的是一个「自证清白」的口子</h2>
 * <p>原先 {@code PENDING → READY} 由客户端在登记请求里报 {@code uploadStatus} 驱动 ——
 * 前端可以报 {@code READY} 而实际没上传，此时列表显示「可下载」、点击后 404
 * （{@code UploadStatus} 的类注释把它记为<strong>已知的信任缺口</strong>）。
 * 现在改由 M19 的 {@code stat()} 核实结果驱动。
 *
 * <h2>⚠️⚠️ 为什么「订阅事件」与「登记时查快照」<u>两件都要做</u></h2>
 * <p>M19 的 {@code 01-module-design} D10 规定的顺序是「{@code ③ 核实 → ④ 登记}」——
 * 也就是说，<strong>事件往往在附件行存在之前就发完了</strong>。
 * 只订阅事件的话，那种顺序下会「事件到了、行还没有」→ 影响 0 行 →
 * 附件<strong>永远停在 {@code PENDING}</strong>。
 *
 * <p>因此两条路径必须都有：
 * <table border="1">
 *   <caption>两个顺序各自的兜底</caption>
 *   <tr><th>客户端顺序</th><th>靠谁置位</th></tr>
 *   <tr><td>先核实、后登记（D10 的顺序）</td>
 *       <td>{@code TaskAttachmentCommandService#register} 里的 {@code findSnapshot}</td></tr>
 *   <tr><td>先登记、后核实</td><td><strong>本类</strong>的 {@code onVerified}</td></tr>
 * </table>
 *
 * <h2>幂等</h2>
 * <p>{@code UPDATE … WHERE storage_key = ?} 第二次执行影响 0 行
 * （{@code Nexora_Storage/06-event-contract.md} §6.3）—— 重复投递没有副作用。
 *
 * <h2>事务时机</h2>
 * <p>{@link ApplicationModuleListener} 在<strong>发布方事务提交后</strong>执行，
 * 因此不会读到 M19 还没提交的状态。
 *
 * <h2>⚠️ 为什么 bean 名要显式写成 {@code taskStorageObjectEventListener}</h2>
 * <p>本类与 M07 的 {@code com.nexora.requirement.infrastructure.StorageObjectEventListener}
 * <strong>简单类名相同</strong>，而 Spring 的默认 bean 名是「简单类名首字母小写」——
 * 于是两个 {@code @Component} 会争同一个 bean 名
 * （{@code ConflictingBeanDefinitionException}），<strong>整个应用上下文起不来</strong>。
 *
 * <p>⚠️ 这与 M07 的 Mapper javadoc 里那条约定一致：
 * 「<strong>只有出现同名类时才由后加入的模块负责改名</strong>」——
 * M08 是后加入的，因此由本模块改名。
 */
@Component("taskStorageObjectEventListener")
public class StorageObjectEventListener {

    private static final Logger log = LoggerFactory.getLogger(StorageObjectEventListener.class);

    private final TaskAttachmentRepository attachmentRepository;

    /**
     * 构造订阅者。
     *
     * @param attachmentRepository 附件仓储
     */
    public StorageObjectEventListener(TaskAttachmentRepository attachmentRepository) {
        this.attachmentRepository = attachmentRepository;
    }

    /**
     * 核实通过 → 附件置 {@code READY}。
     *
     * @param event 核实事件
     */
    @ApplicationModuleListener
    public void onVerified(StorageObjectVerifiedEvent event) {
        int affected = attachmentRepository.updateStatusByStorageKey(
                event.tenantId(), event.key(), UploadStatus.READY);
        if (affected == 0) {
            // ⚠️ 0 行**不是异常**：D10 的顺序是「先核实、后登记」，
            //    因此事件先到、行后建是常态 —— 那种情形由登记时的 findSnapshot 兜底。
            log.debug(
                    "对象 {} 已核实，但本租户还没有用它登记的附件（等待登记侧兜底）", event.key());
        }
    }

    /**
     * 核实失败 → 附件置 {@code FAILED}（可重试）。
     *
     * @param event 失败事件
     */
    @ApplicationModuleListener
    public void onFailed(StorageObjectFailedEvent event) {
        int affected = attachmentRepository.updateStatusByStorageKey(
                event.tenantId(), event.key(), UploadStatus.FAILED);
        if (affected == 0) {
            log.debug("对象 {} 核实失败，但本租户还没有用它登记的附件", event.key());
        }
    }
}
