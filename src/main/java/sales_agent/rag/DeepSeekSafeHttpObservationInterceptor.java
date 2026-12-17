package sales_agent.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

final class DeepSeekSafeHttpObservationInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger LOGGER = LoggerFactory.getLogger(DeepSeekSafeHttpObservationInterceptor.class);
    private static final int MAX_METADATA_BODY_BYTES = 64 * 1024;
    private static final Set<String> ALLOWED_ERROR_TYPES = Set.of(
            "invalid_request_error",
            "authentication_error",
            "permission_error",
            "payment_required_error",
            "rate_limit_error",
            "server_error"
    );
    private static final Set<String> ALLOWED_ERROR_CODES = Set.of(
            "invalid_request_error",
            "invalid_api_key",
            "insufficient_balance",
            "permission_denied",
            "model_not_found",
            "context_length_exceeded",
            "rate_limit_exceeded",
            "server_error",
            "internal_server_error"
    );

    private final ObjectMapper objectMapper;
    private final ProxyMode proxyMode;

    DeepSeekSafeHttpObservationInterceptor(ObjectMapper objectMapper, ProxyMode proxyMode) {
        this.objectMapper = objectMapper;
        this.proxyMode = proxyMode;
    }

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        ClientHttpResponse response = execution.execute(request, body);
        int httpStatus = response.getStatusCode().value();
        if (httpStatus < 400) {
            return response;
        }

        long declaredLength = response.getHeaders().getContentLength();
        if (declaredLength > MAX_METADATA_BODY_BYTES) {
            logFailure(httpStatus, SafeErrorMetadata.NONE);
            return response;
        }

        InputStream responseStream = response.getBody();
        byte[] prefix = responseStream.readNBytes(MAX_METADATA_BODY_BYTES + 1);
        if (prefix.length > MAX_METADATA_BODY_BYTES) {
            logFailure(httpStatus, SafeErrorMetadata.NONE);
            return new PrefixedClientHttpResponse(response, prefix, responseStream);
        }

        SafeErrorMetadata metadata = safeMetadata(prefix);
        logFailure(httpStatus, metadata);
        return new ReplayableClientHttpResponse(response, prefix);
    }

    private void logFailure(int httpStatus, SafeErrorMetadata metadata) {
        LOGGER.warn(
                "event=deepseek_http_failed httpStatus={} category={} errorType={} errorCode={} proxyMode={}",
                httpStatus,
                HttpFailureCategory.from(httpStatus),
                metadata.errorType(),
                metadata.errorCode(),
                proxyMode.value()
        );
    }

    private SafeErrorMetadata safeMetadata(byte[] responseBody) {
        if (responseBody.length == 0 || responseBody.length > MAX_METADATA_BODY_BYTES) {
            return SafeErrorMetadata.NONE;
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode error = root == null ? null : root.get("error");
            if (error == null || !error.isObject()) {
                return SafeErrorMetadata.NONE;
            }
            return new SafeErrorMetadata(
                    allowedValue(error.get("type"), ALLOWED_ERROR_TYPES),
                    allowedValue(error.get("code"), ALLOWED_ERROR_CODES)
            );
        } catch (RuntimeException ignored) {
            return SafeErrorMetadata.NONE;
        }
    }

    private static String allowedValue(JsonNode value, Set<String> allowedValues) {
        if (value == null || !value.isTextual()) {
            return "none";
        }
        String candidate = value.asText();
        return allowedValues.contains(candidate) ? candidate : "none";
    }

    static ProxyMode detectProxyMode(URI target) {
        if (hasText(System.getProperty("https.proxyHost")) || hasText(System.getProperty("http.proxyHost"))) {
            return ProxyMode.EXPLICIT;
        }
        try {
            ProxySelector selector = ProxySelector.getDefault();
            if (selector == null) {
                return ProxyMode.DIRECT;
            }
            List<Proxy> proxies = selector.select(target);
            boolean proxied = proxies != null && proxies.stream()
                    .anyMatch(proxy -> proxy != null && proxy.type() != Proxy.Type.DIRECT);
            return proxied ? ProxyMode.SYSTEM : ProxyMode.DIRECT;
        } catch (RuntimeException ignored) {
            return ProxyMode.UNKNOWN;
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    enum ProxyMode {
        DIRECT("direct"),
        SYSTEM("system"),
        EXPLICIT("explicit"),
        UNKNOWN("unknown");

        private final String value;

        ProxyMode(String value) {
            this.value = value;
        }

        String value() {
            return value;
        }
    }

    enum HttpFailureCategory {
        BAD_REQUEST,
        UNAUTHORIZED,
        PAYMENT_REQUIRED,
        FORBIDDEN,
        NOT_FOUND,
        UNPROCESSABLE_ENTITY,
        RATE_LIMITED,
        SERVER_ERROR,
        HTTP_ERROR;

        static HttpFailureCategory from(int status) {
            return switch (status) {
                case 400 -> BAD_REQUEST;
                case 401 -> UNAUTHORIZED;
                case 402 -> PAYMENT_REQUIRED;
                case 403 -> FORBIDDEN;
                case 404 -> NOT_FOUND;
                case 422 -> UNPROCESSABLE_ENTITY;
                case 429 -> RATE_LIMITED;
                default -> status >= 500 && status < 600 ? SERVER_ERROR : HTTP_ERROR;
            };
        }
    }

    private record SafeErrorMetadata(String errorType, String errorCode) {
        private static final SafeErrorMetadata NONE = new SafeErrorMetadata("none", "none");
    }

    private static final class ReplayableClientHttpResponse implements ClientHttpResponse {

        private final ClientHttpResponse delegate;
        private final byte[] responseBody;

        private ReplayableClientHttpResponse(ClientHttpResponse delegate, byte[] responseBody) {
            this.delegate = delegate;
            this.responseBody = responseBody;
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return delegate.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return delegate.getHeaders();
        }

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(responseBody);
        }

        @Override
        public void close() {
            Arrays.fill(responseBody, (byte) 0);
            delegate.close();
        }
    }

    private static final class PrefixedClientHttpResponse implements ClientHttpResponse {

        private final ClientHttpResponse delegate;
        private final byte[] prefix;
        private final InputStream responseBody;

        private PrefixedClientHttpResponse(
                ClientHttpResponse delegate,
                byte[] prefix,
                InputStream remainder
        ) {
            this.delegate = delegate;
            this.prefix = prefix;
            this.responseBody = new SequenceInputStream(new ByteArrayInputStream(prefix), remainder);
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return delegate.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return delegate.getHeaders();
        }

        @Override
        public InputStream getBody() {
            return responseBody;
        }

        @Override
        public void close() {
            try {
                responseBody.close();
            } catch (IOException ignored) {
                // The delegate is still closed below.
            } finally {
                Arrays.fill(prefix, (byte) 0);
                delegate.close();
            }
        }
    }
}
