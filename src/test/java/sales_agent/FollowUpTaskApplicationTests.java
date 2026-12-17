package sales_agent;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import sales_agent.dto.CompleteFollowUpTaskRequest;
import sales_agent.dto.CreateCustomerRequest;
import sales_agent.dto.CreateFollowUpRequest;
import sales_agent.dto.CreateFollowUpTaskRequest;
import sales_agent.dto.FollowUpTaskResponse;
import sales_agent.service.CustomerService;
import sales_agent.service.FollowUpService;
import sales_agent.service.FollowUpTaskService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class FollowUpTaskApplicationTests {
    private static final LocalDateTime DEADLINE = LocalDateTime.of(2031, 1, 5, 14, 30);
    private static final CompleteFollowUpTaskRequest COMPLETION =
            new CompleteFollowUpTaskRequest("MEETING", "已确认库存同步延迟与异常率两项指标。");

    @Autowired CustomerService customers;
    @Autowired FollowUpService followUps;
    @Autowired FollowUpTaskService tasks;
    private final List<Long> customerIds = new ArrayList<>();

    @AfterEach
    void cleanCustomers() {
        customerIds.forEach(customers::delete);
    }

    @Test
    void draftUsesLatestFollowUpWithoutWritingATaskAndCompletionWritesTimeline() {
        Long customerId = newCustomer();
        followUps.create(customerId, new CreateFollowUpRequest("PHONE", "询问是否有试用计划", null, null));
        var latest = followUps.create(customerId, new CreateFollowUpRequest(
                "MEETING", "讨论试用范围", "客户同意试用，待客户确认验收指标。", DEADLINE)).orElseThrow();

        var draft = tasks.draft(customerId).orElseThrow();
        assertThat(draft.sourceFollowUpId()).isEqualTo(latest.id());
        assertThat(draft.title()).isEqualTo("跟进：客户确认验收指标");
        assertThat(draft.suggestedDueAt()).isEqualTo(DEADLINE);
        assertThat(tasks.findPage(customerId, 0, 5).orElseThrow().items()).isEmpty();

        var request = new CreateFollowUpTaskRequest(draft.title(), "测试人员", DEADLINE,
                latest.id(), UUID.randomUUID().toString());
        var task = tasks.create(customerId, request).orElseThrow();
        var completed = tasks.complete(customerId, task.id(), COMPLETION).orElseThrow();

        assertThat(completed.completedAt()).isNotNull();
        var timeline = followUps.findPageByCustomerId(customerId, 0, 10).orElseThrow();
        assertThat(completed.completionFollowUpId()).isEqualTo(timeline.items().getFirst().id());
        assertThat(timeline.items().getFirst().result()).isEqualTo(COMPLETION.result());
        assertThat(timeline.totalElements()).isEqualTo(3);
    }

    @Test
    void concurrentRetriesCreateOneTaskAndOneCompletionRecord() throws Exception {
        Long customerId = newCustomer();
        var request = new CreateFollowUpTaskRequest("核对交付范围", "测试人员", DEADLINE,
                null, UUID.randomUUID().toString());
        var createBarrier = new CyclicBarrier(2);
        var completeBarrier = new CyclicBarrier(2);
        try (var worker = Executors.newFixedThreadPool(2)) {
            var first = worker.submit(() -> {
                createBarrier.await(5, TimeUnit.SECONDS);
                return tasks.create(customerId, request).orElseThrow();
            });
            var second = worker.submit(() -> {
                createBarrier.await(5, TimeUnit.SECONDS);
                return tasks.create(customerId, request).orElseThrow();
            });
            FollowUpTaskResponse task = first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS).id()).isEqualTo(task.id());

            var finishFirst = worker.submit(() -> {
                completeBarrier.await(5, TimeUnit.SECONDS);
                return tasks.complete(customerId, task.id(), COMPLETION).orElseThrow();
            });
            var finishSecond = worker.submit(() -> {
                completeBarrier.await(5, TimeUnit.SECONDS);
                return tasks.complete(customerId, task.id(), COMPLETION).orElseThrow();
            });
            assertThat(finishFirst.get(10, TimeUnit.SECONDS).completionFollowUpId())
                    .isEqualTo(finishSecond.get(10, TimeUnit.SECONDS).completionFollowUpId());
        }
        assertThat(tasks.findPage(customerId, 0, 5).orElseThrow().items()).hasSize(1);
        assertThat(followUps.findPageByCustomerId(customerId, 0, 10).orElseThrow().totalElements()).isEqualTo(1);
    }

    @Test
    void crossCustomerSourceAndConflictingRetryAreRejected() {
        Long customerId = newCustomer();
        Long otherCustomerId = newCustomer();
        Long source = followUps.create(otherCustomerId, new CreateFollowUpRequest(
                "MEETING", "另一位客户的记录", null, null)).orElseThrow().id();
        String requestId = UUID.randomUUID().toString();
        assertThatThrownBy(() -> tasks.create(customerId,
                new CreateFollowUpTaskRequest("核对记录", "测试人员", DEADLINE, source, requestId)))
                .isInstanceOf(IllegalArgumentException.class);
        var task = tasks.create(customerId,
                new CreateFollowUpTaskRequest("核对记录", "测试人员", DEADLINE, null, requestId)).orElseThrow();
        assertThat(tasks.complete(otherCustomerId, task.id(), COMPLETION)).isEmpty();
        assertThatThrownBy(() -> tasks.create(customerId,
                new CreateFollowUpTaskRequest("另一个任务", "测试人员", DEADLINE, null, requestId)))
                .isInstanceOf(FollowUpTaskService.Conflict.class);

        assertThatThrownBy(() -> tasks.complete(customerId, task.id(), new CompleteFollowUpTaskRequest("SMS", "结果")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(tasks.findPage(customerId, 0, 5).orElseThrow().items().getFirst().completedAt()).isNull();
        assertThat(followUps.findPageByCustomerId(customerId, 0, 5).orElseThrow().items()).isEmpty();

        tasks.complete(customerId, task.id(), COMPLETION).orElseThrow();
        assertThatThrownBy(() -> tasks.complete(customerId, task.id(),
                new CompleteFollowUpTaskRequest("MEETING", "不同的完成结果")))
                .isInstanceOf(FollowUpTaskService.Conflict.class);
    }

    private Long newCustomer() {
        Long id = customers.create(new CreateCustomerRequest(
                "任务测试-" + UUID.randomUUID(), null, null, "HIGH")).id();
        customerIds.add(id);
        return id;
    }
}
