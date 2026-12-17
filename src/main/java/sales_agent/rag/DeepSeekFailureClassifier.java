package sales_agent.rag;

import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import javax.net.ssl.SSLException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeoutException;

final class DeepSeekFailureClassifier {

    private DeepSeekFailureClassifier() {
    }

    static Details classify(Throwable failure) {
        List<Throwable> chain = causeChain(failure);
        String outerType = typeName(failure);
        String rootType = chain.isEmpty() ? outerType : typeName(chain.getLast());
        Integer httpStatus = structuredHttpStatus(chain);

        Category category = firstMatchingCategory(chain, httpStatus);
        return new Details(category, outerType, rootType, httpStatus);
    }

    private static List<Throwable> causeChain(Throwable failure) {
        if (failure == null) {
            return List.of();
        }
        List<Throwable> chain = new ArrayList<>();
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = failure;
        while (current != null && visited.add(current)) {
            chain.add(current);
            current = current.getCause();
        }
        return chain;
    }

    private static Integer structuredHttpStatus(List<Throwable> chain) {
        return chain.stream()
                .filter(RestClientResponseException.class::isInstance)
                .map(RestClientResponseException.class::cast)
                .map(exception -> exception.getStatusCode().value())
                .findFirst()
                .orElse(null);
    }

    private static Category firstMatchingCategory(List<Throwable> chain, Integer httpStatus) {
        if (contains(chain, UnknownHostException.class)) {
            return Category.DNS;
        }
        if (contains(chain, SSLException.class)) {
            return Category.TLS;
        }
        if (contains(chain, ConnectException.class)) {
            return Category.CONNECTION;
        }
        if (contains(chain, SocketTimeoutException.class)
                || contains(chain, HttpTimeoutException.class)
                || contains(chain, TimeoutException.class)) {
            return Category.TIMEOUT;
        }
        if (chain.stream().anyMatch(DeepSeekFailureClassifier::isResponseConversionFailure)) {
            return Category.RESPONSE_CONVERSION;
        }
        if (httpStatus != null) {
            if (httpStatus >= 400 && httpStatus < 500) {
                return Category.HTTP_CLIENT_ERROR;
            }
            if (httpStatus >= 500 && httpStatus < 600) {
                return Category.HTTP_SERVER_ERROR;
            }
            return Category.HTTP_ERROR;
        }
        if (contains(chain, NonTransientAiException.class)) {
            return Category.NON_TRANSIENT_AI;
        }
        if (contains(chain, TransientAiException.class)) {
            return Category.TRANSIENT_AI;
        }
        if (contains(chain, ResourceAccessException.class)) {
            return Category.RESOURCE_ACCESS;
        }
        return Category.UNKNOWN;
    }

    private static boolean isResponseConversionFailure(Throwable failure) {
        if (failure instanceof HttpMessageConversionException) {
            return true;
        }
        String className = failure.getClass().getName();
        return className.startsWith("tools.jackson.") || className.startsWith("com.fasterxml.jackson.");
    }

    private static boolean contains(List<Throwable> chain, Class<? extends Throwable> type) {
        return chain.stream().anyMatch(type::isInstance);
    }

    private static String typeName(Throwable failure) {
        return failure == null ? "none" : failure.getClass().getName();
    }

    enum Category {
        NON_TRANSIENT_AI,
        TRANSIENT_AI,
        HTTP_CLIENT_ERROR,
        HTTP_SERVER_ERROR,
        HTTP_ERROR,
        RESOURCE_ACCESS,
        DNS,
        TLS,
        CONNECTION,
        TIMEOUT,
        RESPONSE_CONVERSION,
        UNKNOWN
    }

    record Details(Category category, String outerType, String rootType, Integer httpStatus) {
    }
}
