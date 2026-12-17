package sales_agent.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CreateFollowUpRequest;
import sales_agent.dto.FollowUpPageResponse;
import sales_agent.dto.FollowUpResponse;
import sales_agent.entity.FollowUpEntity;
import sales_agent.mapper.CustomerMapper;
import sales_agent.mapper.FollowUpMapper;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class FollowUpService {

    private static final Set<String> VALID_CHANNELS = Set.of("PHONE", "WECHAT", "EMAIL", "MEETING");

    private final FollowUpMapper followUpMapper;
    private final CustomerMapper customerMapper;

    public FollowUpService(FollowUpMapper followUpMapper, CustomerMapper customerMapper) {
        this.followUpMapper = followUpMapper;
        this.customerMapper = customerMapper;
    }

    @Transactional
    public Optional<FollowUpResponse> create(Long customerId, CreateFollowUpRequest request) {
        if (customerMapper.findById(customerId).isEmpty()) {
            return Optional.empty();
        }
        if (request == null) {
            throw new IllegalArgumentException("Follow-up information must not be null");
        }

        FollowUpEntity followUp = new FollowUpEntity();
        followUp.setCustomerId(customerId);
        followUp.setChannel(normalizeChannel(request.channel()));
        followUp.setContent(normalizeContent(request.content()));
        followUp.setResult(normalizeResult(request.result()));
        followUp.setNextFollowUpAt(request.nextFollowUpAt());
        followUpMapper.insert(followUp);

        return followUpMapper.findById(followUp.getId()).map(this::toResponse);
    }

    public Optional<FollowUpPageResponse> findPageByCustomerId(Long customerId, int page, int size) {
        if (customerMapper.findById(customerId).isEmpty()) {
            return Optional.empty();
        }
        validatePage(page, size);

        long totalElements = followUpMapper.countByCustomerId(customerId);
        long offset = (long) page * size;
        List<FollowUpResponse> items = followUpMapper.findPageByCustomerId(customerId, offset, size).stream()
                .map(this::toResponse)
                .toList();
        int totalPages = totalElements == 0 ? 0 : (int) ((totalElements + size - 1) / size);
        return Optional.of(new FollowUpPageResponse(items, page, size, totalElements, totalPages));
    }

    private void validatePage(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be greater than or equal to 0");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }
    }

    private String normalizeChannel(String channel) {
        if (channel == null || channel.isBlank()) {
            throw new IllegalArgumentException("channel must not be blank");
        }
        String normalized = channel.trim().toUpperCase(Locale.ROOT);
        if (!VALID_CHANNELS.contains(normalized)) {
            throw new IllegalArgumentException("channel must be PHONE, WECHAT, EMAIL, or MEETING");
        }
        return normalized;
    }

    private String normalizeContent(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("content must not be blank");
        }
        String normalized = content.trim();
        if (normalized.length() > 2000) {
            throw new IllegalArgumentException("content must not exceed 2000 characters");
        }
        return normalized;
    }

    private String normalizeResult(String result) {
        if (result == null || result.isBlank()) {
            return null;
        }
        String normalized = result.trim();
        if (normalized.length() > 1000) {
            throw new IllegalArgumentException("result must not exceed 1000 characters");
        }
        return normalized;
    }

    private FollowUpResponse toResponse(FollowUpEntity followUp) {
        return new FollowUpResponse(
                followUp.getId(),
                followUp.getCustomerId(),
                followUp.getChannel(),
                followUp.getContent(),
                followUp.getResult(),
                followUp.getNextFollowUpAt(),
                followUp.getCreatedAt()
        );
    }
}
