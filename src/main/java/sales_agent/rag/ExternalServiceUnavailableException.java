package sales_agent.rag;

public class ExternalServiceUnavailableException extends RuntimeException {

    private final Stage stage;

    public ExternalServiceUnavailableException(String message) {
        this(Stage.UNKNOWN, message, null);
    }

    public ExternalServiceUnavailableException(String message, Throwable cause) {
        this(Stage.UNKNOWN, message, cause);
    }

    public ExternalServiceUnavailableException(Stage stage, String message, Throwable cause) {
        super(message, cause);
        this.stage = stage;
    }

    public Stage stage() {
        return stage;
    }

    public enum Stage {
        EMBEDDING, VECTOR_INDEX, ANSWER_MODEL, DISABLED, UNKNOWN
    }
}
