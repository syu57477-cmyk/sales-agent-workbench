package sales_agent.agent;

public class CustomerQueryUnavailableException extends RuntimeException {

    public CustomerQueryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
