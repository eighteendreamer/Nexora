# API 测试脚本

Write-Host "=== Nexora API 测试 ===" -ForegroundColor Cyan
Write-Host ""

# 健康检查
Write-Host "测试 Health API..." -ForegroundColor Yellow
try {
    $response = Invoke-RestMethod -Uri "http://localhost:8080/api/health" -Method Get
    Write-Host "✓ Health API 正常" -ForegroundColor Green
    Write-Host "  状态: $($response.data.status)" -ForegroundColor Gray
    Write-Host "  版本: $($response.data.version)" -ForegroundColor Gray
    Write-Host "  时间: $($response.data.timestamp)" -ForegroundColor Gray
} catch {
    Write-Host "✗ Health API 失败: $_" -ForegroundColor Red
}

Write-Host ""

# Actuator Health
Write-Host "测试 Actuator Health..." -ForegroundColor Yellow
try {
    $response = Invoke-RestMethod -Uri "http://localhost:8080/actuator/health" -Method Get
    Write-Host "✓ Actuator Health 正常" -ForegroundColor Green
    Write-Host "  状态: $($response.status)" -ForegroundColor Gray
} catch {
    Write-Host "✗ Actuator Health 失败: $_" -ForegroundColor Red
}

Write-Host ""

# Swagger UI
Write-Host "测试 Swagger UI..." -ForegroundColor Yellow
try {
    $response = Invoke-WebRequest -Uri "http://localhost:8080/api/swagger-ui.html" -Method Get -UseBasicParsing
    if ($response.StatusCode -eq 200) {
        Write-Host "✓ Swagger UI 可访问" -ForegroundColor Green
        Write-Host "  URL: http://localhost:8080/api/swagger-ui.html" -ForegroundColor Gray
    }
} catch {
    Write-Host "✗ Swagger UI 失败: $_" -ForegroundColor Red
}

Write-Host ""
Write-Host "=== 测试完成 ===" -ForegroundColor Cyan
