package sales_agent.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CompleteFollowUpTaskRequest;
import sales_agent.dto.CreateFollowUpRequest;
import sales_agent.dto.CreateFollowUpTaskRequest;
import sales_agent.dto.FollowUpTaskDraft;
import sales_agent.dto.FollowUpTaskPageResponse;
import sales_agent.dto.FollowUpTaskResponse;
import sales_agent.entity.FollowUpTask;
import sales_agent.mapper.CustomerMapper;
import sales_agent.mapper.FollowUpMapper;
import sales_agent.mapper.FollowUpTaskMapper;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class FollowUpTaskService {
    private static final Pattern PENDING_ACTION = Pattern.compile("(?:^|[，,；;。])\\s*待([^，,；;。\\r\\n]{2,90})");
    private final CustomerMapper customers;
    private final FollowUpMapper followUps;
    private final FollowUpTaskMapper tasks;
    private final FollowUpService followUpService;

    public FollowUpTaskService(CustomerMapper customers, FollowUpMapper followUps,
                               FollowUpTaskMapper tasks, FollowUpService followUpService) {
        this.customers = customers;
        this.followUps = followUps;
        this.tasks = tasks;
        this.followUpService = followUpService;
    }

    @Transactional(readOnly = true)
    public Optional<FollowUpTaskDraft> draft(Long customerId) {
        if (customers.findById(customerId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(followUps.findPageByCustomerId(customerId, 0, 1).stream().findFirst()
                .map(latest -> {
                    String summary = latest.getResult() == null ? latest.getContent() : latest.getResult();
                    var pending = PENDING_ACTION.matcher(summary);
                    String title = pending.find() ? "跟进：" + pending.group(1).strip() : "联系客户确认下一步安排";
                    LocalDateTime suggested = latest.getNextFollowUpAt();
                    if (suggested != null && !suggested.isAfter(LocalDateTime.now())) {
                        suggested = null;
                    }
                    return new FollowUpTaskDraft(title, latest.getId(), summary, suggested);
                })
                .orElseGet(() -> new FollowUpTaskDraft("安排首次沟通并确认客户需求", null, null, null)));
    }

    @Transactional(readOnly = true)
    public Optional<FollowUpTaskPageResponse> findPage(Long customerId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be nonnegative and size must be from 1 through 100");
        }
        if (customers.findById(customerId).isEmpty()) {
            return Optional.empty();
        }
        int totalPages = (int) ((tasks.count(customerId) + size - 1) / size);
        var items = tasks.findPage(customerId, (long) page * size, size).stream()
                .map(FollowUpTaskService::toResponse)
                .toList();
        return Optional.of(new FollowUpTaskPageResponse(items, page, totalPages));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Optional<FollowUpTaskResponse> create(Long customerId, CreateFollowUpTaskRequest request) {
        if (customers.findById(customerId).isEmpty()) {
            return Optional.empty();
        }
        String requestId = normalizeRequestId(request.requestId());
        String title = required(request.title(), "title", 160);
        String assignee = required(request.assignee(), "assignee", 100);
        if (request.dueAt() == null || request.dueAt().getYear() < 1000 || request.dueAt().getYear() > 9999) {
            throw new IllegalArgumentException("dueAt must be a date between the years 1000 and 9999");
        }
        LocalDateTime dueAt = request.dueAt().truncatedTo(ChronoUnit.SECONDS);
        Long sourceId = request.sourceFollowUpId();
        if (sourceId != null && followUps.findById(sourceId)
                .filter(followUp -> customerId.equals(followUp.getCustomerId())).isEmpty()) {
            throw new IllegalArgumentException("source follow-up does not belong to this customer");
        }
        try {
            tasks.insert(customerId, title, assignee, dueAt, sourceId, requestId);
        } catch (DuplicateKeyException exception) {
            FollowUpTask existing = tasks.findByRequest(customerId, requestId).orElseThrow(() -> exception);
            if (!existing.title().equals(title) || !existing.assignee().equals(assignee)
                    || !existing.dueAt().equals(dueAt) || !Objects.equals(existing.sourceFollowUpId(), sourceId)) {
                throw new Conflict("requestId already belongs to a different task");
            }
            return Optional.of(toResponse(existing));
        }
        return tasks.findByRequest(customerId, requestId).map(FollowUpTaskService::toResponse);
    }

    @Transactional
    public Optional<FollowUpTaskResponse> complete(Long customerId, Long taskId, CompleteFollowUpTaskRequest request) {
        String channel = required(request.channel(), "channel", 20).toUpperCase(Locale.ROOT);
        String result = required(request.result(), "result", 1000);
        Optional<FollowUpTask> found = tasks.findForCompletion(customerId, taskId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        FollowUpTask task = found.get();
        if (task.completedAt() != null) {
            var existing = followUps.findById(task.completionFollowUpId()).orElseThrow();
            if (!channel.equals(existing.getChannel()) || !result.equals(existing.getResult())) {
                throw new Conflict("task was already completed with a different result");
            }
            return Optional.of(toResponse(task));
        }

        var followUp = followUpService.create(customerId,
                new CreateFollowUpRequest(channel, "完成跟进任务：" + task.title(), result, null)).orElseThrow();
        if (tasks.complete(taskId, followUp.id()) != 1) {
            throw new IllegalStateException("Task completion did not update the expected row");
        }
        return tasks.findForCompletion(customerId, taskId).map(FollowUpTaskService::toResponse);
    }

    private static String required(String value, String field, int length) {
        if (value == null || value.isBlank() || value.strip().length() > length) {
            throw new IllegalArgumentException(field + " must have between 1 and " + length + " characters");
        }
        return value.strip();
    }

    private static String normalizeRequestId(String value) {
        String input = required(value, "requestId", 36);
        String normalized = UUID.fromString(input).toString();
        if (!normalized.equalsIgnoreCase(input)) {
            throw new IllegalArgumentException("requestId must be a UUID");
        }
        return normalized;
    }

    private static FollowUpTaskResponse toResponse(FollowUpTask task) {
        return new FollowUpTaskResponse(task.id(), task.customerId(), task.title(), task.assignee(), task.dueAt(),
                task.sourceFollowUpId(), task.createdAt(), task.completedAt(), task.completionFollowUpId());
    }

    public static class Conflict extends RuntimeException {
        public Conflict(String message) {
            super(message);
        }
    }
}
