package sales_agent.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CreateCustomerRequest;
import sales_agent.dto.CustomerPageResponse;
import sales_agent.dto.CustomerResponse;
import sales_agent.dto.UpdateCustomerRequest;
import sales_agent.entity.CustomerEntity;
import sales_agent.mapper.CustomerMapper;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class CustomerService {

    private static final Set<String> VALID_INTENTION_LEVELS = Set.of("HIGH", "MEDIUM", "LOW");

    private final CustomerMapper customerMapper;

    public CustomerService(CustomerMapper customerMapper) {
        this.customerMapper = customerMapper;
    }

    @Transactional
    public CustomerResponse create(CreateCustomerRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("客户信息不能为空");
        }

        CustomerEntity customer = new CustomerEntity();
        customer.setName(normalizeRequiredName(request.name()));
        customer.setEmail(normalizeOptionalField(request.email()));
        customer.setPhone(normalizeOptionalField(request.phone()));
        customer.setIntentionLevel(normalizeIntentionLevel(request.intentionLevel()));

        customerMapper.insert(customer);
        return toResponse(customer);
    }

    public Optional<CustomerResponse> findById(Long id) {
        return customerMapper.findById(id).map(this::toResponse);
    }

    public List<CustomerResponse> findByName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("客户姓名不能为空");
        }

        String normalizedName = name.trim();
        return customerMapper.findByName(normalizedName).stream()
                .map(this::toResponse)
                .toList();
    }

    public CustomerPageResponse findPage(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be greater than or equal to 0");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }

        long totalElements = customerMapper.countAll();
        long offset = (long) page * size;
        List<CustomerResponse> items = customerMapper.findPage(offset, size).stream()
                .map(this::toResponse)
                .toList();
        int totalPages = totalElements == 0 ? 0 : (int) ((totalElements + size - 1) / size);
        return new CustomerPageResponse(items, page, size, totalElements, totalPages);
    }

    @Transactional
    public Optional<CustomerResponse> update(Long id, UpdateCustomerRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Customer information must not be null");
        }

        CustomerEntity customer = new CustomerEntity();
        customer.setId(id);
        customer.setName(normalizeRequiredName(request.name()));
        customer.setEmail(normalizeOptionalField(request.email()));
        customer.setPhone(normalizeOptionalField(request.phone()));
        customer.setIntentionLevel(normalizeIntentionLevel(request.intentionLevel()));

        if (customerMapper.update(customer) == 0) {
            return Optional.empty();
        }
        return customerMapper.findById(id).map(this::toResponse);
    }

    @Transactional
    public boolean delete(Long id) {
        return customerMapper.deleteById(id) > 0;
    }

    private CustomerResponse toResponse(CustomerEntity customer) {
        return new CustomerResponse(
                customer.getId(),
                customer.getName(),
                customer.getEmail(),
                customer.getPhone(),
                customer.getIntentionLevel()
        );
    }

    private String normalizeRequiredName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("客户姓名不能为空");
        }
        return name.trim();
    }

    private String normalizeOptionalField(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String normalizeIntentionLevel(String intentionLevel) {
        if (intentionLevel == null || intentionLevel.isBlank()) {
            throw new IllegalArgumentException("客户意向等级不能为空");
        }

        String normalizedLevel = intentionLevel.trim().toUpperCase(Locale.ROOT);
        if (!VALID_INTENTION_LEVELS.contains(normalizedLevel)) {
            throw new IllegalArgumentException("客户意向等级必须为 HIGH、MEDIUM 或 LOW");
        }
        return normalizedLevel;
    }
}
