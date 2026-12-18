package com.nexora.testcase.adapter.output.execution;

import com.nexora.testcase.api.TestProvider;
import com.nexora.testcase.infrastructure.TestExecutionSettings;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 唯一外部执行适配器；不执行脚本，仅发起受签名保护的 HTTP 请求。 */
@Component
public class HttpTestProvider implements TestProvider {
    private final TestExecutionSettings settings;
    private final JsonMapper mapper;

    public HttpTestProvider(TestExecutionSettings settings, JsonMapper mapper) {
        this.settings = settings;
        this.mapper = mapper;
    }

    @Override
    public RunStart start(RunRequest request) {
        String provider = settings.required(request.tenantId(), TestExecutionSettings.PROVIDER_CODE);
        String body = mapper.writeValueAsString(request);
        String response = send(request.tenantId(), "/runs", body, "POST");
        return mapper.readValue(response, RunStart.class);
    }

    @Override
    public RunStatus status(RunQuery request) {
        String response = send(request.tenantId(), "/runs/" + request.externalRunId(), "", "GET");
        return mapper.readValue(response, RunStatus.class);
    }

    @Override
    public void cancel(RunQuery request) {
        send(request.tenantId(), "/runs/" + request.externalRunId() + "/cancel", "", "POST");
    }

    private String send(long tenantId, String path, String body, String method) {
        if (!settings.enabled(tenantId)) {
            throw new IllegalStateException("外部测试执行未启用");
        }
        String base = settings.required(tenantId, TestExecutionSettings.BASE_URL);
        String secret = settings.required(tenantId, TestExecutionSettings.SIGNING_SECRET);
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String signature = sign(secret, timestamp + "." + body);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(settings.timeout(tenantId))
                .header("Content-Type", "application/json")
                .header("X-Nexora-Timestamp", timestamp)
                .header("X-Nexora-Signature", signature);
        builder = method.equals("GET") ? builder.GET() : builder.method(method,
                HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        try {
            HttpResponse<String> response = HttpClient.newHttpClient().send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("外部执行服务返回 HTTP " + response.statusCode());
            }
            return response.body();
        } catch (IOException ex) {
            throw new IllegalStateException("外部执行服务不可用");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("外部执行服务调用被中断");
        }
    }

    static String sign(String secret, String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Webhook 签名计算失败", ex);
        }
    }
}
