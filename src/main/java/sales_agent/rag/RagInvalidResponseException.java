package sales_agent.rag;

public class RagInvalidResponseException extends RuntimeException {

    public RagInvalidResponseException(String message) {
        super(message);
    }

    public RagInvalidResponseException(String message, Throwable cause) {
        super(message, cause);
    }
}
