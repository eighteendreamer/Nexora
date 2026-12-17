/**
 * 密码长度口径（前端唯一可信来源）。
 *
 * <p>⚠️ 必须与后端 {@code nexora.iam.password.min-length} 的默认值保持一致
 * （当前 8，见 {@code PasswordPolicy.DEFAULT_MIN_LENGTH}）。两处不一致时，
 * 用户会遇到「前端放行、后端拒绝」或反之 —— 提示语与实际闸门对不上。
 *
 * <p>前端的校验只是即时反馈，**真正的闸门是后端 `PasswordPolicy`**。
 */
export const PASSWORD_MIN_LENGTH = 8;

/** 密码长度上限，与后端 `@Size(max = 64)` 口径一致。 */
export const PASSWORD_MAX_LENGTH = 64;
