/**
 * 需求主体写操作的 TanStack Query 封装（更新 / 移动）。
 *
 * **没有「删除需求」**：需求不做物理删除，退出流程的唯一入口是 `cancel`
 * （在 `use-requirement-workflow.ts` 里）。这是模块设计的有意取舍——
 * 需求是研发过程的记录，「删掉它」会让「为什么当初做了这个」永远无法回答。
 *
 * 两个写操作都是**乐观锁**（`version` 必填），不匹配返回 409
 * `REQUIREMENT_CONCURRENT_MODIFICATION`。并发冲突的呈现必须区别于普通报错
 * （决策 D106：**保留用户输入**，提供「刷新最新数据 / 以我的修改覆盖」），
 * 由 `RequirementFormDialog` 与 `RequirementMoveDialog` 处理。
 */
import { useMutation, useQueryClient } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type { MoveRequirementPayload, UpdateRequirementPayload } from "../types";

import { invalidateRequirementViews, requirementKeys } from "./use-requirements";

/**
 * 更新需求基本信息（局部更新）。
 *
 * **请求体由 `buildUpdatePayload` 组装**，它保证「值」与「clear 标志」不同时出现
 * ——后端在命令构造之前就拒绝这种矛盾输入（400），且错误信息与真正的原因无关。
 */
export function useUpdateRequirement(requirementId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: UpdateRequirementPayload) =>
      requirementApi.update(requirementId, payload),
    onSuccess: () => {
      invalidateRequirementViews(queryClient, requirementId);
    },
  });
}

/**
 * 移动需求（**高危**：会批量改后代的物化路径）。
 *
 * 响应带 `affectedDescendants`——界面必须如实反馈「连带改动了 N 个后代」，
 * 否则用户不知道这次移动的影响面（这也是「不做拖拽」的理由之一，决策 D100）。
 */
export function useMoveRequirement(requirementId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: MoveRequirementPayload) => requirementApi.move(requirementId, payload),
    onSuccess: () => {
      invalidateRequirementViews(queryClient, requirementId);
    },
  });
}

/**
 * 失效需求模板缓存（模板增删改后调用）。
 *
 * 模板是**共享配置**：改一个模板会影响所有项目的「创建需求」对话框，
 * 因此失效根 key 而不是单条详情。
 */
export function useInvalidateRequirementTemplates() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: requirementKeys.templates() });
  };
}
