package com.nexora.notification.adapter.output.persistence;

import static com.nexora.notification.adapter.output.persistence.entity.table.NotificationPreferenceEntityTableDef.NOTIFICATION_PREFERENCE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.notification.adapter.output.persistence.entity.NotificationPreferenceEntity;
import com.nexora.notification.adapter.output.persistence.mapper.NotificationPreferenceMapper;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.PreferenceCategory;
import com.nexora.notification.domain.repository.NotificationPreferenceRepository;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 偏好仓储实现。
 *
 * <h2>⚠️⚠️ {@code replaceAll} 必须<u>先删后插</u></h2>
 * <p>只做「插入/更新」而不删，会让「<strong>取消勾选</strong>」<strong>静默失效</strong> ——
 * 被取消的那条还在库里，仍然是「明确关闭」。
 * 而接口语义是「这份清单<strong>就是</strong>全部」（{@code 04} §3.5）。
 *
 * <h2>⚠️ 越权防线：清单里的每一行都必须属于同一个（租户 × 用户）</h2>
 * <p>本方法在写入前<strong>逐行断言</strong> —— 否则一次 {@code PUT} 能改到别人的偏好，
 * 而那是<strong>不会报错</strong>的越权。
 */
@Repository
public class NotificationPreferenceRepositoryImpl implements NotificationPreferenceRepository {

    private final NotificationPreferenceMapper notificationPreferenceMapper;

    /**
     * 构造。
     *
     * @param notificationPreferenceMapper 偏好 Mapper
     */
    public NotificationPreferenceRepositoryImpl(
            NotificationPreferenceMapper notificationPreferenceMapper) {
        this.notificationPreferenceMapper = notificationPreferenceMapper;
    }

    @Override
    public List<NotificationPreference> listByUser(long tenantId, long userId) {
        List<NotificationPreferenceEntity> entities =
                notificationPreferenceMapper.selectListByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_PREFERENCE_ENTITY.TENANT_ID.eq(tenantId))
                                .and(NOTIFICATION_PREFERENCE_ENTITY.USER_ID.eq(userId))
                                // ⚠️ 稳定顺序：让「界面上勾选框的顺序」可预测
                                .orderBy(
                                        NOTIFICATION_PREFERENCE_ENTITY.CHANNEL.asc(),
                                        NOTIFICATION_PREFERENCE_ENTITY.CATEGORY.asc()));
        return entities.stream().map(NotificationPreferenceRepositoryImpl::toDomain).toList();
    }

    @Override
    public int replaceAll(
            long tenantId, long userId, List<NotificationPreference> preferences) {
        // ⚠️⚠️ 逐行断言归属 —— 否则一次 PUT 能改到别人的偏好（且不报错）
        for (NotificationPreference preference : preferences) {
            if (preference.tenantId() != tenantId || preference.userId() != userId) {
                throw new IllegalArgumentException(
                        "偏好清单里出现了不属于该用户的行（tenantId=" + preference.tenantId()
                                + ", userId=" + preference.userId() + "）");
            }
        }

        // ① 先删该用户的全部行 —— 只「插入/更新」会让「取消勾选」静默失效
        notificationPreferenceMapper.deleteByQuery(
                QueryWrapper.create()
                        .where(NOTIFICATION_PREFERENCE_ENTITY.TENANT_ID.eq(tenantId))
                        .and(NOTIFICATION_PREFERENCE_ENTITY.USER_ID.eq(userId)));

        // ② 再插入新清单
        for (NotificationPreference preference : preferences) {
            notificationPreferenceMapper.insert(toEntity(preference));
        }
        return preferences.size();
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 聚合
     */
    private static NotificationPreference toDomain(NotificationPreferenceEntity entity) {
        return NotificationPreference.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getUserId(),
                NotificationChannel.parse(entity.getChannel()),
                new PreferenceCategory(entity.getCategory()),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedBy(),
                entity.getUpdatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion());
    }

    /**
     * 领域 → 实体。
     *
     * @param preference 聚合
     * @return 实体
     */
    private static NotificationPreferenceEntity toEntity(NotificationPreference preference) {
        NotificationPreferenceEntity entity = new NotificationPreferenceEntity();
        // ⚠️ 不设 id：整体替换是「删掉重建」，让数据库发新 id
        entity.setTenantId(preference.tenantId());
        entity.setUserId(preference.userId());
        entity.setChannel(preference.channel().name());
        entity.setCategory(preference.category().value());
        entity.setEnabled(preference.enabled());
        entity.setVersion(preference.version());
        entity.setCreatedBy(preference.createdBy());
        entity.setCreatedAt(preference.createdAt());
        entity.setUpdatedBy(preference.updatedBy());
        entity.setUpdatedAt(preference.updatedAt());
        return entity;
    }
}
