package sales_agent.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import sales_agent.entity.FollowUpTask;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Mapper
public interface FollowUpTaskMapper {
    String COLUMNS = """
            id, customer_id, title, assignee, due_at, source_follow_up_id, request_id,
            created_at, completed_at, completion_follow_up_id
            """;

    @Insert("""
            INSERT INTO customer_tasks (customer_id, title, assignee, due_at, source_follow_up_id, request_id)
            VALUES (#{customerId}, #{title}, #{assignee}, #{dueAt}, #{sourceFollowUpId}, #{requestId})
            """)
    int insert(Long customerId, String title, String assignee, LocalDateTime dueAt, Long sourceFollowUpId,
               String requestId);

    @Select("SELECT " + COLUMNS + " FROM customer_tasks WHERE customer_id = #{customerId} AND request_id = #{requestId}")
    Optional<FollowUpTask> findByRequest(Long customerId, String requestId);

    @Select("SELECT " + COLUMNS + " FROM customer_tasks WHERE id = #{taskId} AND customer_id = #{customerId} FOR UPDATE")
    Optional<FollowUpTask> findForCompletion(Long customerId, Long taskId);

    @Select("SELECT " + COLUMNS + """
            FROM customer_tasks
            WHERE customer_id = #{customerId}
            ORDER BY CASE WHEN completed_at IS NULL THEN 0 ELSE 1 END, due_at, id
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<FollowUpTask> findPage(Long customerId, long offset, int limit);

    @Select("SELECT COUNT(*) FROM customer_tasks WHERE customer_id = #{customerId}")
    long count(Long customerId);

    @Update("""
            UPDATE customer_tasks
            SET completed_at = CURRENT_TIMESTAMP, completion_follow_up_id = #{followUpId}
            WHERE id = #{taskId} AND completed_at IS NULL
            """)
    int complete(Long taskId, Long followUpId);
}
