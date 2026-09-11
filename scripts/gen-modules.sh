#!/usr/bin/env bash
# 生成 Nexora 后端各模块的 Maven 骨架（pom.xml + package-info.java）
# 依据：实施文档 §3.1 模块体系、§5 仓库结构、§6 单模块标准目录
#       AGENTS.md「模块对外名称统一使用 Nexora_<模块名称>」
# 用法：bash scripts/gen-modules.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
BACKEND="$ROOT/backend"

PARENT_GROUP="com.nexora"
PARENT_ARTIFACT="nexora-backend"
PARENT_VERSION="0.0.1-SNAPSHOT"

# 模块清单：目录名|Java 包名|中文名
# Core Modules（方案 §3.1）
CORE_MODULES="
Nexora_Tenant|tenant|租户
Nexora_Organization|organization|组织人员
Nexora_IAM|iam|身份与访问管理
Nexora_System|system|系统管理
Nexora_Audit|audit|审计
"

# Business Modules（方案 §3.1）
BUSINESS_MODULES="
Nexora_Project|project|项目
Nexora_Requirement|requirement|需求
Nexora_Task|task|任务
Nexora_Issue|issue|缺陷
Nexora_TestCase|testcase|测试用例
Nexora_Server|server|服务器
Nexora_Resource|resource|资源发现
Nexora_Monitor|monitor|监控
Nexora_Log|log|日志
Nexora_CICD|cicd|持续集成与交付
Nexora_Deployment|deployment|部署
Nexora_Artifact|artifact|制品
Nexora_Database|database|数据库
Nexora_Report|report|报表
Nexora_Storage|storage|对象存储
Nexora_Notification|notification|通知
Nexora_Billing|billing|计费
Nexora_AI|ai|人工智能
"

write_pom() {
  local file="$1" artifact="$2" desc="$3"
  cat > "$file" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>

  <parent>
    <groupId>${PARENT_GROUP}</groupId>
    <artifactId>${PARENT_ARTIFACT}</artifactId>
    <version>${PARENT_VERSION}</version>
    <relativePath>../../pom.xml</relativePath>
  </parent>

  <artifactId>${artifact}</artifactId>
  <name>${artifact}</name>
  <description>Nexora ${desc}模块</description>

  <dependencies>
    <!-- 所有模块共享 Nexora_Core 提供的平台基础能力（统一响应、异常、TraceId、审计、权限基础） -->
    <dependency>
      <groupId>${PARENT_GROUP}</groupId>
      <artifactId>Nexora_Core</artifactId>
    </dependency>
  </dependencies>
</project>
EOF
}

write_package_info() {
  local file="$1" pkg="$2" title="$3" type="$4"
  {
    echo "/**"
    echo " * Nexora ${title}模块。"
    echo " *"
    echo " * <p>模块边界与依赖规则见 AGENTS.md 与实施文档 §4。"
    echo " */"
    if [ -n "$type" ]; then
      echo "@org.springframework.modulith.ApplicationModule(type = org.springframework.modulith.ApplicationModule.Type.${type})"
    else
      echo "@org.springframework.modulith.ApplicationModule"
    fi
    echo "package ${pkg};"
  } > "$file"
}

generate() {
  local base_dir="$1" dir="$2" pkg="$3" title="$4" type="$5"
  local module_dir="$BACKEND/$base_dir/$dir"
  local java_dir="$module_dir/src/main/java/com/nexora/${pkg//./\/}"

  mkdir -p "$java_dir"
  write_pom "$module_dir/pom.xml" "$dir" "$title"
  write_package_info "$java_dir/package-info.java" "com.nexora.${pkg}" "$title" "$type"
  echo "  生成 $base_dir/$dir  ->  com.nexora.${pkg}"
}

echo "生成 Core Modules ..."
for line in $CORE_MODULES; do
  [ -z "$line" ] && continue
  IFS='|' read -r dir pkg title <<< "$line"
  generate "modules" "$dir" "$pkg" "$title" ""
done

echo "生成 Business Modules ..."
for line in $BUSINESS_MODULES; do
  [ -z "$line" ] && continue
  IFS='|' read -r dir pkg title <<< "$line"
  generate "modules" "$dir" "$pkg" "$title" ""
done

echo "生成 Plugin Modules ..."
generate "plugins" "Nexora_Plugin_API" "plugin.api" "插件扩展接口" "OPEN"

echo "完成。"
