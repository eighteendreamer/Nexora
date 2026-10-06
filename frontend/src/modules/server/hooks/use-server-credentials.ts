/**
 * 服务器凭据的读写 hook。
 *
 * ## ⚠️⚠️ 本文件里<u>没有</u>「读凭据内容」的 hook
 *
 * 不是「还没做」，是**刻意不做** —— 后端**没有那个端点**
 * （`04-api-contract.md` §1.2：既没有 `GET /server-credentials/{id}`，
 * 也没有 `/secret` 子路径）。
 *
 * `00-scope.md` §2.2 的判据：**「不存在」比「置空」强** ——
 * 一个「返回空密钥」的端点**将来可能被改成返回真密钥**，而不存在的端点不会。
 * 后端那条约束在**类型层面**成立（`ServerCredentialResponse` 没有承载密钥的字段），
 * 前端这一侧对应地**不定义**任何 `secret` / `plaintext` 读取函数。
 *
 * ## ⚠️ `plaintext` **只进不出**
 *
 * 它只出现在 {@link useCreateCredential} / {@link useRotateCredential} 的
 * **请求**里。任何响应类型（`ServerCredential`）都没有这个字段。
 * 因此「把密钥写进日志或状态」在前端这一侧同样不可能 ——
 * 它压根不在任何返回值里。
 *
 * ## ⚠️ 退役的前置条件是「无 `ACTIVE` 引用」
 *
 * `referencedByCount` 由列表接口下发，界面据此**提前禁用**退役按钮，
 * 而不是让用户点了才收到 409。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { serverApi } from "../api";
import type {
  CreateServerCredentialPayload,
  RotateServerCredentialPayload,
} from "../types";

import { serverKeys } from "./use-server-keys";

/**
 * 凭据列表（**只含元数据**）。
 *
 * @returns TanStack Query 结果
 */
export function useCredentials() {
  return useQuery({
    queryKey: serverKeys.credentials(),
    queryFn: () => serverApi.listCredentials(),
  });
}

/**
 * 新建凭据。
 *
 * @returns mutation
 */
export function useCreateCredential() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateServerCredentialPayload) => serverApi.createCredential(payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 轮换凭据（**高危**）。
 *
 * ⚠️ 轮换会把**引用它的服务器**全部打回 `UNKNOWN`（还没用新凭据连过），
 * 因此要失效整个模块的缓存。
 *
 * @returns mutation
 */
export function useRotateCredential() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      credentialId,
      ...payload
    }: { credentialId: number } & RotateServerCredentialPayload) =>
      serverApi.rotateCredential(credentialId, payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 退役凭据（**高危 + 不可逆**）。
 *
 * @returns mutation
 */
export function useRetireCredential() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ credentialId, version }: { credentialId: number; version: number }) =>
      serverApi.retireCredential(credentialId, version),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}
