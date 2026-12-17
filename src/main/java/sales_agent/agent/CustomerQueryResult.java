package sales_agent.agent;

import java.util.List;

public record CustomerQueryResult(
        Status status,
        List<CustomerQueryCustomer> customers
) {

    public CustomerQueryResult {
        customers = List.copyOf(customers);
    }

    public enum Status {
        FOUND,
        NOT_FOUND,
        AMBIGUOUS,
        INVALID_ARGUMENT
    }
}
