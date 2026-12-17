package sales_agent.agent;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import sales_agent.dto.CustomerResponse;
import sales_agent.dto.FollowUpResponse;
import sales_agent.service.CustomerService;
import sales_agent.service.FollowUpService;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class CustomerQueryService {

    static final int MAX_NAME_CODE_POINTS = 100;
    static final int MAX_SUMMARY_CODE_POINTS = 160;

    private static final Pattern EMAIL = Pattern.compile(
            "(?i)(?<![\\p{Alnum}._%+-])[\\p{Alnum}._%+-]+@[\\p{Alnum}.-]+\\.[A-Z]{2,}(?![\\p{Alnum}._%+-])");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+?86[- ]?)?1[3-9]\\d{9}(?!\\d)");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final CustomerService customerService;
    private final FollowUpService followUpService;

    public CustomerQueryService(CustomerService customerService, FollowUpService followUpService) {
        this.customerService = customerService;
        this.followUpService = followUpService;
    }

    @Transactional(readOnly = true)
    public CustomerQueryResult query(CustomerQueryInput input) {
        String customerName = normalizeCustomerName(input);
        if (customerName == null) {
            return new CustomerQueryResult(CustomerQueryResult.Status.INVALID_ARGUMENT, List.of());
        }

        try {
            List<CustomerResponse> customers = customerService.findByName(customerName);
            if (customers.isEmpty()) {
                return new CustomerQueryResult(CustomerQueryResult.Status.NOT_FOUND, List.of());
            }
            List<CustomerQueryCustomer> results = customers.stream()
                    .map(this::toToolCustomer)
                    .toList();
            CustomerQueryResult.Status status = results.size() == 1
                    ? CustomerQueryResult.Status.FOUND
                    : CustomerQueryResult.Status.AMBIGUOUS;
            return new CustomerQueryResult(status, results);
        } catch (IllegalArgumentException exception) {
            return new CustomerQueryResult(CustomerQueryResult.Status.INVALID_ARGUMENT, List.of());
        } catch (RuntimeException exception) {
            throw new CustomerQueryUnavailableException("Customer query failed", exception);
        }
    }

    private CustomerQueryCustomer toToolCustomer(CustomerResponse customer) {
        Optional<FollowUpResponse> latestFollowUp = followUpService
                .findPageByCustomerId(customer.id(), 0, 1)
                .flatMap(page -> page.items().stream().findFirst());
        return new CustomerQueryCustomer(
                customer.id(),
                customer.name(),
                customer.intentionLevel(),
                latestFollowUp.map(FollowUpResponse::createdAt).orElse(null),
                latestFollowUp.map(CustomerQueryService::safeSummary).orElse(null)
        );
    }

    private static String normalizeCustomerName(CustomerQueryInput input) {
        if (input == null || !StringUtils.hasText(input.customerName())) {
            return null;
        }
        String normalized = input.customerName().strip();
        return normalized.codePointCount(0, normalized.length()) <= MAX_NAME_CODE_POINTS ? normalized : null;
    }

    static String safeSummary(FollowUpResponse followUp) {
        String source = StringUtils.hasText(followUp.result()) ? followUp.result() : followUp.content();
        if (!StringUtils.hasText(source)) {
            return null;
        }
        String normalized = WHITESPACE.matcher(source).replaceAll(" ").strip();
        String masked = EMAIL.matcher(normalized).replaceAll("[EMAIL]");
        masked = PHONE.matcher(masked).replaceAll("[PHONE]");
        if (masked.codePointCount(0, masked.length()) <= MAX_SUMMARY_CODE_POINTS) {
            return masked;
        }
        int end = masked.offsetByCodePoints(0, MAX_SUMMARY_CODE_POINTS);
        return masked.substring(0, end) + "…";
    }
}
