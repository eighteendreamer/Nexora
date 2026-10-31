# Nexora_Server　M10　测试计划

> 承接前八份。依据：§49（测试策略）/ §50（CI 质量门禁）/ §52（DoD）/ §58（高危命令）。
> **本文件的验收核心是 §7**：`00-scope` §5 的 15 条「必须避免」逐条落点。

---

## 1. 测试分层

| 层 | 数量 | 位置 | 跑法 |
|---|---|---|---|
| **单元** | ~96 | `modules/Nexora_Server/src/test/` | `mvn -pl modules/Nexora_Server test` |
| **集成** | ~118 | `Nexora_App/src/test/java/com/nexora/server/` | `mvn install`（**带 `-Dnexora.test.datasource=local`**） |
| **架构** | ~28 | `Nexora_App/src/test/java/com/nexora/architecture/` | 同集成 |
| **前端** | ~30 | `frontend/src/modules/server/` | `npx vitest run` |
| **E2E** | 0（登记在案） | — | §5.2 |

### 1.1 ⚠️ 本模块的测试重点与 M01–M09 都不同

| 项 | M01–M09 | **M10** |
|---|---|---|
| **加密列** | ❌ 没有 | ✅ **有**（`server_credential.encrypted_secret`）—— **本项目第一次** |
| **外部系统** | 只有数据库 | ✅ **数据库 + 被管的服务器**（SSH） |
| **能改别人的东西** | ❌ 不能（只改自己的数据） | ✅ **能**（执行命令、重启、传文件） |
| **复合外键** | M01–M08 单列；M09 单列 | ✅ **复合**（`(tenant_id, x)`） |
| **WebSocket** | ❌ 没有 | ✅ **有**（本项目第一个 WS） |

**因此 M10 有三类 M01–M09 没有的测试**：

1. **密文往返与「明文不落库」**（§3.4）
2. **SSH 传输层的行为**（用**假 SSH 服务器**，§3.7）
3. **WebSocket 协议**（§5.3）

### 1.2 与 `05-permission-matrix.md` §七 的关系（**不重复**）

`05-permission-matrix.md` §七 列了 **7 条权限相关的守卫测试**。
本文件**只引用编号，不重写**（同一规则一个实现）。

---

## 2. 单元测试（用例 1–96）

### 2.1 ⚠️ `CommandPolicy`（用例 1–30，**本模块最重要的一组**）

§58 明列 9 条危险命令。**逐条枚举**（不是抽样）：

| 用例 | 输入 | 期望 |
|---|---|---|
| 1–9 | §58 的 9 条原文（`rm -rf /` / `mkfs` / `dd` / `shutdown` / `reboot` / `iptables flush` / `docker system prune` / `DROP DATABASE` / `TRUNCATE`） | `CONFIRM`（§58 的默认） |
| 10 | `sudo rm -rf /` | `CONFIRM`（**前缀不影响**） |
| 11 | `rm  -rf   /`（多空格） | `CONFIRM`（**空白归一化**） |
| 12 | `rm -fr /`（参数顺序换） | `CONFIRM` |
| 13 | `rm --recursive --force /`（长选项） | `CONFIRM` |
| 14 | `\rm -rf /`（转义） | `CONFIRM` |
| 15 | `/bin/rm -rf /`（全路径） | `CONFIRM` |
| 16 | `rm -rf /` 出现在**参数位置**（`echo "rm -rf /"`） | ⚠️ **`ALLOW`** —— **见下** |
| 17 | `ls -la` | `ALLOW` |
| 18 | `systemctl status nginx` | `ALLOW` |
| 19 | 空字符串 | ⚠️ **抛错**（`CommandText` 值对象拒绝） |
| 20 | 仅空白 | 同上 |
| 21 | 4096 字符（上限） | 正常判定 |
| 22 | 4097 字符 | **抛错**（超长，防绕过正则） |
| 23–30 | **规则的顺序**：构造一个同时命中两条规则的命令 | 返回**先匹配的那条** |

> ⚠️ **用例 16 是本组最需要写清的一条**：
> `echo "rm -rf /"` **是安全的**（它只是打印一个字符串），
> 而**正则无法区分**「执行」与「引用」。
> **本模块的取舍：`ALLOW`** —— 即「**不试图理解语义，只做字面匹配**」。
>
> **理由**：试图理解语义（比如解析引号）会引入一个**不完整的 shell 解析器**，
> 而它**在边界上一定出错**（shell 的语法比任何实现者想的都复杂）。
> **宁可漏报（漏掉 `echo "rm -rf /"` 这种无害的），也不误报**
> （误报会让用户学会「换个写法绕过」，而那时他绕过的是**真正的危险命令**）。
>
> ⚠️ **这条取舍必须写进 `07-ui-pages.md` 的界面文案**：
> **不能让用户以为「平台能拦住所有危险命令」。**

**为什么这组要用「用例编号」而不是 `@ParameterizedTest`**：
9 条命令的**期望值各不相同**（都是 `CONFIRM` 但命中的**规则 id 不同**），
参数化会把「哪条规则命中」这个信息压掉。
**逐条枚举让「9 条规则里少配了一条」能被精确发现**。

### 2.2 值对象（用例 31–60）

| 用例 | 值对象 | 覆盖 |
|---|---|---|
| 31–36 | `HostAddress` | IPv4 / IPv6（含方括号）/ 域名 / 非法 / **空** / ⚠️ **不做 DNS 解析**（断言 `isLiteral()` 对 `169.254.169.254` 返回 `true` 且**没有网络调用**） |
| 37–42 | `SshUser` | 正常 / 空 / 超长 / ⚠️ **以 `-` 开头被拒**（`02-domain-model` D4）/ 含空格 / 含换行 |
| 43–46 | `SshPort` | 1 / 65535 / 0 / 65536 |
| 47–50 | `ServerName` | 1 / 128 / 0 / 129 字符 |
| 51–54 | `CommandText` | 非空 / 4096 / 4097 / 仅空白 |
| 55–58 | `HostKeyFingerprint` | 正常 / `sha256` 长度不对 / 空算法 / 正常 |
| 59–60 | `CredentialName` | 正常 / 超长 |

### 2.3 `ServerCredentialPolicy`（用例 61–70）

| 用例 | 覆盖 |
|---|---|
| 61–64 | `requireValidPlaintext`：`SSH_KEY` 的合法/非法格式；`PASSWORD` 的合法/非法 |
| 65–70 | `fingerprintOf`：`ssh-ed25519` / `rsa-sha2-512` / `ecdsa-sha2-nistp256` 三种公钥的指纹计算 + 非法输入 |

> ⚠️ **指纹计算的期望值是「固定字面量」而不是「再算一遍」**：
> 用同一个实现算两次再比较，**测不出实现本身的错误**。
> 用例里的期望值来自**已知的正确值**（用 `ssh-keygen -lf` 对同一公钥算出的）。

### 2.4 枚举一致性（用例 71–80，**照抄 M08 / M09**）

| 用例 | 覆盖 |
|---|---|
| 71–74 | `OnlineStatus` / `ServerEnvironment` / `CredentialType` / `CredentialStatus` 的取值 ↔ 库层 CHECK **一一对应** |
| 75–80 | 每个枚举的 `valueOf` 对非法值抛错 |

#### 2.4.1 ✅ 已落地：`ServerEnumConsistencyTest`（18 项，2026-10-30）

**测试类不抄库层字面量，而是从迁移文件里解析出来比对。** 抄一份副本只能证明「我抄得对」，
证明不了「库层与领域层一致」——而后者才是要守的东西。

| # | 用例 | 守的约束 |
|---|---|---|
| 1 | 凭据类型与库层一致 | `ck_server_credential_type` + `ck_server_credential_fingerprint_by_type` |
| 2 | 凭据状态与库层一致 | `ck_server_credential_status`（两态，`RETIRED` 终态） |
| 3 | 服务器环境与库层一致 | `ck_server_environment`（`PROD` 才算生产） |
| 4 | 在线状态与库层一致 | `ck_server_online_status`（`UNKNOWN` ≠ `OFFLINE`） |
| 5 | **★★ 密文前缀与密钥格式一致** | `ck_server_credential_secret_prefix` |
| 6 | 指纹与凭据类型一致 | `ck_server_credential_fingerprint_by_type` 的双向 |
| 7 | 端口范围与库层一致 | `ck_server_port_range`（**两张表各一次**） |
| 8 | ssh 用户名与库层一致 | `ck_server_ssh_user_no_dash_prefix` / `ck_server_ssh_user_length` |
| 9 | 名称长度与库层一致 | 四个 `*_name_length`（64/64/64/128） |
| 10 | **请求体的长度约束与库层一致** | `ck_server_group_name_length` ↔ DTO `@Size` |
| 11 | 主机地址长度与库层一致 | `ck_server_host_length` / `ck_server_host_not_blank` |
| 12 | 标签颜色与库层一致 | `ck_server_tag_color_format` |
| 13 | 主机密钥三元组与库层一致 | `ck_server_host_key_all_or_none` |
| 14 | 命令哈希与库层一致 | `ck_command_log_sha256_format` |
| 15 | 命令摘要与库层一致 | `ck_command_log_digest_not_blank` |
| 16 | 指标数组形状与库层一致 | `ck_metric_{disk,io,net}_is_array` |
| 17 | 指标数值范围与库层一致 | `ck_metric_cpu_range` + `ck_metric_proc_running_le_total` |
| 18 | 租户正数与领域层一致 | 八处 `*_tenant_positive` |

**★ 用例 5 是本模块最值钱的一条，因为 `V1003` 是一个「守卫本该拦住」的真实事故：**

`V1000` 把密文前缀写成 `CHECK (encrypted_secret LIKE 'v%:')`。PostgreSQL 的 `LIKE`
是**整串匹配**，因此它的语义是「以 `v` 开头**且以 `:` 结尾**」——而真实密文 `v1:<base64>`
末尾是 base64 字符，**永远不满足**。后果是**任何凭据都插不进去**：创建、轮换、
以及所有依赖凭据的功能全部在第一次写库时报约束违反。而它编译通过、迁移通过、
读代码也像对的。

用例 5 做三件事：① 断言取到的是 `V1003` 重建后的定义（不含 `LIKE`、含 `^v[0-9]+:`）；
② 把 `SecretFormat.encode` 的**真实产物**拿去与库层正则比对；③ **额外证明旧写法会拒绝它**
（`assertThat(ciphertext.endsWith(":")).isFalse()`）。第 ③ 条把 `V1003` 的成因钉死，
防止有人日后把判定改回 `LIKE`。

**⚠️ 三处解析陷阱（本模块踩到了全部三条）：**

| 陷阱 | 现象 | 解法 |
|---|---|---|
| 同一约束定义多次 | `V1003` `DROP` 后重建 `ck_server_credential_secret_prefix` | 按版本顺序扫**全部**迁移，取**最后一次**定义 |
| 前缀重叠 | `ck_server_port_range` 是 `ck_server_port_range_...` 的前缀 | 用**词边界** `CONSTRAINT\s+<name>\b` |
| `DROP` / `COMMENT ON` 干扰 | `V1003` 两者都有，「最后一次出现」落到 `COMMENT ON` 上，块里没有 `CHECK` | 负向断言 `(?<!ON\s)(?<!DROP\s)` |

**⚠️ 同名约束落在两张表**：`ck_server_port_range` 在 `infra.server` 与 `infra.server_port`
各定义一次，取「最后一次」只能看到后者。用例 7 用 `blocks()` 取**全部**并逐块断言
都含 `port BETWEEN 1 AND 65535`——**不能直接比原始块**，因为块会一直截到下一个
`CONSTRAINT `，第二块会带上后面一大段注释，两段文本必然不等。

**⚠️ 刻意不对称，方向必须写明**：

- `ck_metric_proc_running_le_total` 是**库层独有**的跨列约束，领域层**故意不补**。
  它的存在意义就是「解析器把两个字段取反时大声报错」；领域层补一条会把这种
  解析器缺陷**静默吞掉**。用例 17 只断言库层有这条，并在注释里登记原因。
- 分组名 64 **只有 DTO 拦**（聚合层用 `ServerName`，上限 128）。用例 10 因此把
  **DTO 注解的 max 与库层 CHECK 的数字**对齐，并**反向断言**「聚合层构造 65 字符分组名
  不抛」——若哪天有人给聚合层补了校验，这条会红，提示把断言改成「抛」。

**⚠️ 边界必须两侧都测。** 用例 11 第一版只测了「超限被拒」，变异把
`HostAddress.MAX_LENGTH` 从 253 收窄到 250 **仍然全绿**——而那是「合法输入被 400」
的反向漂移。修正为两侧都测，并补了 `点分主机名(int length)` 辅助：
不能用 `"a".repeat(253)`，那是单个 253 字符的标签，违反「标签 ≤ 63」，
会因**另一个原因**被拒绝，把长度边界测成假绿。

**变异验证：12 次，12 红**（含一处 `Nexora_Core` 侧变异，`-pl` 必须写成
`Nexora_Core,modules/Nexora_Server`，否则用的是本地仓库里的旧 jar）：

| # | 变异 | 红 |
|---|---|---|
| 1 | `CredentialType.requiresFingerprint` 指向 `PASSWORD` | 2 |
| 2 | `CredentialStatus.isTerminal` 指向 `ACTIVE` | 1 |
| 3 | `ServerEnvironment.isProduction` 取反 | 1 |
| 4 | `OnlineStatus.isProbed` 指向 `UNKNOWN` | 1 |
| 5 | `SecretFormat` 不再校验版本号是数字（**Core 侧**） | 1 |
| 6 | `SshUser` 不再拒绝 `-` 前缀 | 1 |
| 7 | `SshPort` 上界 65535→65534 | 1 |
| 8 | `ServerTag` 颜色只收 `#RRGGBB` | 1 |
| 9 | `HostAddress` 长度 253→250 | 1（修测试前是 **0**） |
| 10 | `CommandText` 哈希少算一个字节（只算 31 字节） | 1 |
| 11 | `V1003` 版本号允许零位数字（`+`→`*`） | 1 |
| 12 | `V1004` 的 disk 数组形状改成 object | 1 |

> 变异 10 的教训：第一版写成 `Character.toUpperCase(Character.forDigit(...))`，
> **括号配对被破坏导致编译失败**——而「变异编译不过」不等于「测试报红」。
> 改写为 `Arrays.copyOf(hash, 31)`（哈希只算 31 字节 → 62 位十六进制），
> 才是「静默产出错误长度」的缺陷机制。

### 2.5 `ServerConnectionSpec`（用例 81–88）

| 用例 | 覆盖 |
|---|---|
| 81 | ⚠️ **它的任何字段都不含明文凭据**（反射扫描字段名与类型） |
| 82–88 | 构造与校验 |

> ⚠️ **用例 81 是「用测试守住一条设计约束」的典型**：
> `01-module-design` D3 说「方法签名里不出现明文凭据，因此把凭据传进日志在类型层面不可能」。
> 但**有人后来加一个 `String password` 字段，那句话就不成立了** ——
> 而**编译不会报错**。这条用例用**反射**扫一遍字段，把那条设计约束**钉住**。

### 2.6 `CredentialStatus` 状态机（用例 89–96）

| 用例 | 覆盖 |
|---|---|
| 89–92 | 合法边 `ACTIVE → RETIRED`；非法边 `RETIRED → ACTIVE`（**不可逆**） |
| 93–96 | 退役前置条件「无 `ACTIVE` 引用」的**领域方法**行为（有引用时抛 `SERVER_CREDENTIAL_IN_USE`，且**错误信息含服务器名**） |

---

## 3. 集成测试（用例 97–214）

### 3.1 ⚠️ **密文往返**（用例 97–112，**★ 本模块必测，M01–M09 都没有**）

| 用例 | 覆盖 |
|---|---|
| 97 | **写入 → 读回 → 解密，明文完全一致**（含**中文 / 换行 / 特殊字符**的密码） |
| 98 | 同一条明文**两次加密的密文不同**（因为 nonce 随机） |
| 99 | 两条密文**都能解回同一明文** |
| 100 | ⚠️ **明文绝不出现在 `encrypted_secret` 列里**（`LIKE '%明文%'` 查不到） |
| 101 | ⚠️ **库层 `ck_server_credential_secret_prefix` 拦住明文**：手工 `INSERT` 一条不以 `v<数字>:` 开头的值 → **被拒** |
| 102 | `key_version` 与密文头的版本**一致**（同一个返回值写两处，不可能分叉） |
| 103–106 | **篡改密文**（改一个字节）→ 解密**抛错**（GCM 的认证标签生效） |
| 107–108 | **篡改 nonce** → 解密抛错 |
| 109 | 用**错误的主密钥**解密 → 抛错 |
| 110 | `encrypted_secret` 列的类型是 `text`（查 `information_schema`） |
| 111–112 | 轮换后：`rotation_no + 1`、`key_version` 更新、**引用它的服务器被打回 `UNKNOWN`** |

> ⚠️ **用例 100 与 101 是「两条独立的防线」，都要测**：
> 100 是**应用层**没写明文（断言结果），101 是**库层**拦明文（断言约束存在）。
> **只有 100 的话，换一个实现（比如某个 batch 写入路径）就可能绕过** ——
> 而 101 是**不依赖应用代码正确性**的那一道。
> 这与 M04 的「jsonb 列用 varchar 写 → 静默拒绝」是**同一类**教训。

### 3.2 库层约束（用例 113–140，**逐条覆盖 `03-database-design` 的 CHECK**）

**逐条列出**（不是「抽查几条」）：

| 用例 | 约束 | 断言 |
|---|---|---|
| 113 | `ck_server_tenant_positive` | `tenant_id = 0` 被拒 |
| 114 | `ck_server_ssh_user_no_dash_prefix` | `ssh_user = '-oProxyCommand=x'` 被拒 |
| 115 | `ck_server_port_range` | 0 / 65536 被拒 |
| 116 | `ck_server_environment` | 非法枚举被拒 |
| 117 | `ck_server_online_status` | 非法枚举被拒 |
| 118 | **`ck_server_host_key_all_or_none`** | 只写 `host_key_algorithm` 不写 `sha256` → **被拒** |
| 119 | `ck_server_credential_type` | 非法类型被拒 |
| 120 | `ck_server_credential_status` | 非法状态被拒 |
| 121 | **`ck_server_credential_secret_prefix`** | 明文前缀被拒（见 3.1 的 101） |
| 122 | **`ck_server_credential_fingerprint_by_type`** | `PASSWORD` 带 `fingerprint` → 被拒；`SSH_KEY` 不带 → 被拒 |
| 123 | `uk_server_name` | 同租户重名被拒 |
| 124 | `uk_metric_server_time` | 同 `(server, sampled_at)` 插两次 → **被拒**（防心跳重试） |
| 125 | **`ck_command_log_denied_shape`** | 「被拒绝 + 有退出码」→ **被拒** |
| 126 | `ck_server_tag_color_format` | 非法颜色被拒 |
| 127–140 | 其余 CHECK | 逐条 |

> ⚠️ **用例 118 / 122 / 125 是「形状约束」**（不是「范围约束」）：
> 它们拦住的是**部分状态**（三个字段写了一半、类型与字段不匹配、
> 拒绝与退出码并存）。**这类坏状态能存进去，且查询时不报错** ——
> 它们会在**界面渲染时**才暴露，而那时已经很难回溯是哪次写入造成的。

### 3.3 ⚠️ **复合外键的跨租户拒绝**（用例 141–150，**本模块特有**）

| 用例 | 覆盖 |
|---|---|
| 141 | `server.group_id` 指向**另一个租户**的组 → **被拒**（复合外键） |
| 142 | `server.credential_id` 指向另一个租户的凭据 → 被拒 |
| 143 | `server_tag_link` 的 `(tenant_id, server_id)` 跨租户 → 被拒 |
| 144 | `server_tag_link` 的 `(tenant_id, tag_id)` 跨租户 → 被拒 |
| 145–150 | 同租户的正常引用**全部成功**（防「约束太严，正常路径也被拒」） |

> ⚠️ **为什么这组值得单列**：M01–M09 用的是**单列外键**，
> 因此「跨租户引用」在那 9 个模块里**是能存进去的**（只是查询时看不到）。
> **M10 是第一个用复合外键的模块** —— 这组用例是**新机制的验收**。
> 用例 145–150 同样重要：**只测拒绝不测通过，可能把一个「什么都拒绝」的错误实现测成绿的。**

### 3.4 **索引存在性守卫**（用例 151–156）

| 用例 | 覆盖 |
|---|---|
| 151 | ⚠️ **`idx_server_credential` 存在**（查 `pg_indexes`） |
| 152 | `uk_metric_server_time` 存在 |
| 153 | `idx_command_log_server_time` 存在 |
| 154 | `uk_server_group_tenant_id` / `uk_server_tag_tenant_id` / `uk_server_tenant_id` / `uk_server_credential_tenant_id` **四条都在**（复合外键的前提） |
| 155–156 | 表都在 `infra` schema（**不是 `server` 或 `public`**） |

> ⚠️ **用例 151 是「漏了不会报错」的那一类**（`03-database-design` §六）：
> `idx_server_credential` 的缺失只表现为**凭据退役检查变慢**，
> 而慢在小数据量下**完全看不出来**。**只有断言它存在才能守住。**

### 3.5 **指标样本的「未知 vs 0」**（用例 157–164）

| 用例 | 覆盖 |
|---|---|
| 157 | 采集失败时**写 `NULL`**（不是 0） |
| 158 | 读出来是 `NULL`，且**不是 `0`** |
| 159 | `cpu_usage_pct` 的范围约束（0–100） |
| 160–164 | 滚动清理：7 天前的被删、7 天内的保留 |

> ✅ **实现记录（2026-10-12，M13 前置）**：滚动清理**曾被交付但从未被调用**（两个
> `deleteOlderThan` 无生产调用方）——现由 `ServerHousekeepingTask` 接上调度。
> 单测（`ServerHousekeepingTaskTest`，4 例，已绿）：两表**各自的**保留期（7 / 90，差 83 天）/
> 危险值夹取 / 一个失败不阻塞另一个 / 空转不抛。
> ⚠️ **160–164 的「7 天前的被删、7 天内的保留」是<u>集成级</u>验证**（真库真删）——
> 以 `Nexora_App` 的集成测试落点为准（单测只断言「调用 + cutoff 正确」）。

### 3.6 **主机密钥**（用例 165–176）

| 用例 | 覆盖 |
|---|---|
| 165 | 首次连接：指纹**被记录** |
| 166 | 指纹**相同时**连接成功，`host_key_*` **不变** |
| 167 | ⚠️ **指纹变化时连接被拒**（`SERVER_HOST_KEY_CHANGED`） |
| 168 | ⚠️ **指纹变化时 `server.host_key_sha256` 不被改写**（**这是 3.6 最重要的一条**） |
| 169 | 指纹变化时**发了安全事件** |
| 170 | `confirmHostKeyChange` 带**正确的指纹** → 成功 + 发审计 |
| 171 | ⚠️ `confirmHostKeyChange` 带**错误的指纹** → **被拒**（防无脑点确认） |
| 172 | `confirmHostKeyChange` **无权限点** → 403 |
| 173 | 改 `server.host` → `host_key_*` **被清空** + `onlineStatus` 回 `UNKNOWN` |
| 174–176 | 严格模式（`yes`）下未知主机被拒 |

> ⚠️ **用例 168 是本组、也是整个 M10 最要紧的一条**：
> 「自动接受变更」与「不校验」是等价的（`02-domain-model` §4.4）。
> **只有一条测试能区分「实现了 TOFU」与「实现了 `no`」，那就是「变更时不改写」。**

### 3.7 **SSH 传输层**（用例 177–196）

**用一个「假 SSH 服务器」**（`sshd-core` 的 server 端，或 Testcontainers 起一个 `linuxserver/openssh-server`）。

| 用例 | 覆盖 |
|---|---|
| 177 | `probe()` 对可达服务器返回成功 |
| 178 | `probe()` 对**关闭的端口**返回 `CONNECTION_REFUSED` |
| 179 | `probe()` 对**黑洞地址**返回 `TIMEOUT`（用 10.255.255.1 这类不可路由地址） |
| 180 | `probe()` 对**错误凭据**返回 `AUTH_FAILED` |
| 181 | ⚠️ **`probe()` 返回的是「失败分类」而不是原始报错**（`04-api-contract` §三） |
| 182–185 | `execute()`：退出码 / stdout / stderr / 耗时 |
| 186 | ⚠️ **输出超过 `maxOutputBytes` 时被截断且 `truncated = true`** |
| 187 | ⚠️ **`yes` 命令被超时杀掉**（不返回，但也不挂死） |
| 188–190 | `collectMetrics()` 解析一条**固定的 `/proc` 样本**（用桩数据，不依赖真实机器） |
| 191 | ⚠️ **采集失败时返回的字段是 `null`，不是 0** |
| 192–194 | `openSftp()`：列目录 / 读文件 / 上传 |
| 195 | ⚠️ **路径含 `..` 被拒** |
| 196 | ⚠️ **上传到白名单外的路径被拒** |

> ⚠️ **用例 179 的「黑洞地址」需要选一个真的不可路由的地址**，
> 否则测试会**偶发失败**（网络环境不同）。
> 用 `10.255.255.1`（RFC 1918 内**通常不存在**）比用 `192.0.2.1`（TEST-NET）更稳 ——
> 后者在某些云环境里**会被劫持**。

### 3.8 **连接池**（用例 197–206）

| 用例 | 覆盖 |
|---|---|
| 197 | 同一 `(tenantId, serverId)` **复用**同一条连接 |
| 198 | ⚠️ **不同 `tenantId` 不共用**（`01-module-design` D2 的核心） |
| 199 | 空闲超时后连接**被回收** |
| 200 | ⚠️ **凭据轮换后该桶被逐出**（下一次连接用新凭据） |
| 201 | 改 `host` 后该桶被逐出 |
| 202 | 命令被拒 3 次后该桶被逐出 |
| 203–206 | 并发取用同一桶时的行为（**串行**，不并发建连） |

> ⚠️ **用例 198 是 M09 §2.8 那条教训的落点**：
> 「单例 bean 持有每次请求都不同的字段 → 跨租户读到别人的数据，且**不复现**」。
> 连接池是**天然的单例 + 共享状态**，因此**必须专门测租户隔离**。

### 3.9 权限（用例 207–210）

**引用 `05-permission-matrix.md` §七 的 7 条**，不重写。

### 3.10 事件（用例 211–214）

| 用例 | 覆盖 |
|---|---|
| 211 | ⚠️ **心跳但状态未变 → 不发事件**（`06-event-contract` §3.3） |
| 212 | 状态翻转 → 发 1 个事件 |
| 213 | ⚠️ **命令被拦时只发 `ServerCommandDeniedEvent`，不发 `ServerCommandExecutedEvent`** |
| 214 | ⚠️ **凭据事件的载荷不含任何凭据材料**（含 `fingerprint`） |

---

## 4. 架构测试（用例 215–242）

**照抄 M09 的 `TestCaseArchitectureTest` 形状**（6 条）+ 本模块新增：

| 用例 | 规则 |
|---|---|
| 215–220 | M09 的 6 条（领域层不依赖外层 / 应用层不依赖适配器 / 领域层不依赖其它业务模块 / 控制器不依赖仓储 / 事件不依赖服务 / **目标包非空自检**） |
| **221** | ⚠️ **`adapter/output/transport` 不得被 `domain` 依赖**（`ServerTransport` 是**端口**，实现在 adapter） |
| **222** | ⚠️ **`transport/ssh` 与 `transport/agent` 都实现 `ServerTransport`**（两个实现同形） |
| **223** | ⚠️ **`CommandPolicy` 只有一处实现**（扫全仓，断言只有 1 个类实现它） |
| **224** | ⚠️ **`SecretCipher` 的调用点只在 `infrastructure`**（不在 `application` / `adapter` 直接调） |
| 225–242 | 其余（同 M09 的形态） |

> ⚠️ **用例 223 与 224 是「同一规则一个实现」的可执行化**：
> `01-module-design` §2.4 说「两侧共用同一个策略」、
> `00-scope` D1 说「加解密只有一处实现」——
> **这两句话只有写成测试才守得住**（否则某个新路径 import 了另一个实现，不会有任何报错）。

---

## 5. 前端测试与 E2E

### 5.1 前端测试（用例 243–272）

| 用例 | 覆盖 |
|---|---|
| 243–248 | `module.test.ts`：`name` / `artifact` / `order`（**110**）与后端一致；`REGISTERED_MODULES` 里有它；**没有 `projectTabs`** |
| 249–256 | `api.test.ts`：**32 个** REST 端点的路径与参数名（`pageNumber` 不是 `page`）；**不发多值**。⚠️ 原写「31 个」是**数错了**：`§1.2` 的端点编号从 14 重复起（`§1.1` 的最后一个也是 14），按**行数**数应是 32（14+4+8+6）。**路径前缀只加一次**（`/api/v1` 由 `api-client` 统一加，模块里再拼一次会变成 `/api/v1/api/v1/...` 且**不在编译期报错**） |
| **257–262** | ⚠️ **WS 协议**：binary 帧发终端数据 / text 帧发控制消息 / `resize` 只在 `ready` 后发 / 断线**不清屏** / **不自动重连** |
| 263–268 | 组件：`ServerStatusBadge` 的 3+1 值；**指标 `null` 渲染成「—」而不是 `0%`** |
| 269–272 | 权限：无 `server:create` 时 Empty 态**不显示**引导按钮 |

> ⚠️ **用例 257–262 需要把 `WebSocket` 打桩**（jsdom 没有 WS）。
> 打桩的方式与 M09 的 `ProjectLeadPicker` 那次**同一教训**：
> **只断言 jsdom 中可靠可得的部分**（帧的类型与内容），
> **不断言「真实浏览器里能不能连上」** —— 那是 E2E 的事。

### 5.2 E2E（**本阶段收缩为「登记在案」**）

**全仓没有 E2E**（`package.json` 无 playwright / cypress，无 `e2e/` 目录）。
**M10 不引入它** —— 理由与 M09 相同（§49 的 E2E 需要一整套环境与 CI 接入，
不是单模块交付能顺带做的）。

**但 M10 有一件 M09 没有的**：**在线终端本质上是一个 E2E 场景**
（浏览器 ↔ WS ↔ SSH ↔ 真实 shell）。
**登记为「E2E 引入时的第一优先用例」**：

> 打开终端 → 输入 `echo hello` → 看到 `hello` → 改变窗口大小 → 输入 `stty size`
> → 输出的行列数**与窗口一致**（这条能一次性验证 WS 协议 + resize + PTY 三件事）

### 5.3 前端契约测试（**M09 强化，M10 同样需要**）

`TestCaseQueryFacadeImpl` 在 M09 交付时**调用方为零**。
M10 的 `ServerQueryFacade` **同样调用方为零**（M11 / M12 / M13 / M15 都未交付）。

**因此契约测试是主要的替代质量保证**：
断言 `ServerQueryFacade` 的形状（方法签名、返回类型、**不暴露 Entity**）。

---

## 6. 覆盖率与门禁

| 项 | 门禁 |
|---|---|
| 单元 + 集成 | **全绿**（`mvn install`） |
| Checkstyle | **0 违规**（`-Dcheckstyle.config.location=config/checkstyle/checkstyle.xml`） |
| 架构测试 | 全绿 |
| 前端 | `tsc --noEmit` 0 错误 + `eslint` 0 错误 + `vitest` 全绿 + `npm run build` 通过 |
| **新增守卫测试** | ⚠️ **用例 151（索引存在性）/ 168（指纹不被改写）/ 198（池的租户隔离）/ 223（策略唯一实现）** —— 这四条是「漏了不报错」的那一类，**必须存在** |

---

## 7. ⚠️ **`00-scope` §5 的 15 条坑：逐条落点**（**本文件的验收核心**）

| # | 坑 | M10 的落点 | 用例 |
|---|---|---|---|
| 1 | jsonb 列用 varchar 写 → 静默拒绝 | `server.os_info` 是 jsonb | **新增**：断言列类型 + 写入可查（**M09 的 §3.4 同形**） |
| 2 | 持久化层漏实现 → 功能坏了且无报错 | 心跳的写入路径 | **新增**：`collectMetrics` 落库后**可查** |
| 3 | 单例 bean 持有每次请求都不同的字段 | 连接池 | **198** |
| 4 | 仓储的 `insert` 不返回带标识的对象 | 每个 `insert` | **新增**：断言 `id` 非空（**M09 抓到过 3 处**） |
| 5 | 写操作的前置条件在任何读接口里读不到 | 乐观锁 `version` | **新增**：断言每个写端点要的 `version` 都能从某个读响应拿到 |
| 6 | `grep` 命中后就下结论 | — | **不是测试，是纪律** |
| 7 | 状态机只在文档里写、没有守卫测试 | `CredentialStatus` | **89–96** |
| 8 | 两处文档给出相反的决定 | 本模块 9 份文档 | **评审项**（`00-scope` 零点五已说明三处差异） |
| 9 | 「顺手加一个便捷方法」= 第二份实现 | `SecretCipher` / `CommandPolicy` | **223 / 224** |
| 10 | 「只有纯函数」≠「应该做成领域服务」 | `ServerCredentialPolicy` 在服务层（**刻意**，`02-domain-model` §6.1） | — |
| 11 | 集成测试用类级 `@Transactional` + 原生 JDBC → 假失败 | 断言影响行数的用例 | **新增**：不用类级事务（**M09 §2.13**） |
| 12 | jsonb 用字符串相等断言 | `os_info` | **新增**：`SELECT ?::jsonb = ?::jsonb` |
| 13 | `{@link}` 指向不存在的类型不会让编译失败 | 事件清单 / 权限点清单 / 路由清单 | **新增**：三条守卫测试（**M09 的 `EventPackageGuardTest` 同形**） |
| 14 | 模块被后端禁用时菜单不消失 | `module.ts` 的 `name` | **243–248** |
| 15 | 同一事实两份来源 | `key_version` 列 vs 密文头 | **102**（断言两处一致） |

### 7.1 ⚠️ 本模块**新增**的三条守卫测试（坑 13 的落点）

| # | 断言 |
|---|---|
| A | `domain/event` 包下的 `public record` **恰好是 6 个**（扫包，不是抄名单） |
| B | `server:*` 权限点**恰好 23 个**，且**每个都被至少一个端点使用**（`05-permission-matrix` §七 #4） |
| C | **控制器注册的路由恰好 32 条**（`RouteRegistrationTest` 的形态，M08/M09 都有） |

### 7.2 ⚠️ 已知行为（**不是缺陷**）：白名单前缀配成根 `/` ⇒ 全拒

**O-66（2026-10-31 拍板：保持现状 + 写明）。**

`requireUploadable` 的匹配是 `equals(prefix) || startsWith(prefix + "/")`。
`normalizePrefix("/")` 仍是 `/`（不能削成空串 —— `startsWith("")` 会放行一切），
于是配成根时判定退化为 `equals("/") || startsWith("//")` ⇒ **任何非根路径都不匹配**。

- 方向是 **fail-closed**（更严），不会越权；
- 「配根」本身就是异常配置，因此**不加启动期校验**（收益只是早报错）；
- 已由 `ServerFilePathPolicyTest#根前缀不匹配非根路径` 钉住；
- ⚠️ 若哪天有人「顺手修」成「配根 = 放行一切」，那条用例会**红** —— 这正是它的作用。

---

## 8. 下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–9 | `00`–`08` | ✅ |
| 10 | `09-test-plan.md` | ✅ **本稿** |

### 8.1 **设计阶段完成**（10/10 份）

| # | 文件 | 行数 |
|---|---|---|
| 1 | `00-scope.md` | 552 |
| 2 | `01-module-design.md` | 415 |
| 3 | `02-domain-model.md` | 337 |
| 4 | `03-database-design.md` | 599 |
| 5 | `04-api-contract.md` | 519 |
| 6 | `05-permission-matrix.md` | 282 |
| 7 | `06-event-contract.md` | 375 |
| 8 | `07-ui-pages.md` | 296 |
| 9 | `08-reference-projects.md` | 282 |
| 10 | `09-test-plan.md` | **本稿** |

**下一步是编码**：迁移脚本 V1000–V1002 → 领域层 → 持久化层 → api + infrastructure
→ 应用层 → Web 层 → 权限登记 → 三层测试 → 前端。

### 8.2 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **`CommandPolicy` 只做字面匹配，不解析语义**（`echo "rm -rf /"` 放行） | 采用（§2.1 用例 16，附理由） |
| 2 | **不引入 E2E**（但登记「终端」为 E2E 首选用例） | 采用（§5.2） |
| 3 | **四条「漏了不报错」的守卫测试必须有** | 采用（§6） |
| 4 | **新增三条清单类守卫测试**（事件 / 权限点 / 路由） | 采用（§7.1） |
