package sales_agent.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import sales_agent.rag.ExternalServiceUnavailableException;
import sales_agent.rag.RagInvalidResponseException;

import java.util.Map;

@RestControllerAdvice
public class RagExceptionHandler {

    @ExceptionHandler(ExternalServiceUnavailableException.class)
    public ResponseEntity<Map<String, String>> unavailable(ExternalServiceUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "Knowledge AI dependency is unavailable", "stage", exception.stage().name()));
    }

    @ExceptionHandler(RagInvalidResponseException.class)
    public ResponseEntity<Map<String, String>> invalidResponse(RagInvalidResponseException exception) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("error", "Knowledge answer service returned an invalid response"));
    }
}
