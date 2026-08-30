#!/bin/bash
# 测试 Spring Boot 4.0.0 + Kotlin 2.2.21 + Gradle 8.14.5 是否可编译

echo "=== Spring Boot 4.0.0 编译测试 ==="
echo "配置："
echo "- Spring Boot: 4.0.0"
echo "- Kotlin: 2.2.21"
echo "- Gradle: 8.14.5"
echo "- Spring Cloud: 2025.1.0"
echo "- Spring Cloud Alibaba: 2025.1.0.0"
echo ""

# 停止所有 Gradle Daemon
./gradlew --stop

# 仅编译 Kotlin 代码
echo "步骤 1: 编译 Kotlin 代码..."
./gradlew compileKotlin -x jar --console=plain

if [ $? -eq 0 ]; then
    echo "✅ Kotlin 代码编译成功！"
    echo ""
    echo "Spring Boot 4.0.0 + Kotlin 2.2.21 + Gradle 8.14.5 组合可用！"
else
    echo "❌ 编译失败"
    exit 1
fi
