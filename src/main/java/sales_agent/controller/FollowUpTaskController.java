package sales_agent.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import sales_agent.dto.CompleteFollowUpTaskRequest;
import sales_agent.dto.CreateFollowUpTaskRequest;
import sales_agent.dto.FollowUpTaskDraft;
import sales_agent.dto.FollowUpTaskPageResponse;
import sales_agent.dto.FollowUpTaskResponse;
import sales_agent.service.FollowUpTaskService;

import java.util.Map;

@RestController
@RequestMapping("/api/customers/{customerId}/tasks")
public class FollowUpTaskController {
    private final FollowUpTaskService tasks;

    public FollowUpTaskController(FollowUpTaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping
    public FollowUpTaskPageResponse findPage(@PathVariable Long customerId,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "10") int size) {
        return tasks.findPage(customerId, page, size).orElseThrow(FollowUpTaskController::notFound);
    }

    @GetMapping("/draft")
    public FollowUpTaskDraft draft(@PathVariable Long customerId) {
        return tasks.draft(customerId).orElseThrow(FollowUpTaskController::notFound);
    }

    @PostMapping
    public ResponseEntity<FollowUpTaskResponse> create(@PathVariable Long customerId,
                                                       @RequestBody CreateFollowUpTaskRequest request) {
        return ResponseEntity.ok(tasks.create(customerId, request).orElseThrow(FollowUpTaskController::notFound));
    }

    @PostMapping("/{taskId}/complete")
    public FollowUpTaskResponse complete(@PathVariable Long customerId, @PathVariable Long taskId,
                                         @RequestBody CompleteFollowUpTaskRequest request) {
        return tasks.complete(customerId, taskId, request).orElseThrow(FollowUpTaskController::notFound);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalidInput(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(FollowUpTaskService.Conflict.class)
    public ResponseEntity<Map<String, String>> conflict(FollowUpTaskService.Conflict exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", exception.getMessage()));
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer or task was not found");
    }
}
