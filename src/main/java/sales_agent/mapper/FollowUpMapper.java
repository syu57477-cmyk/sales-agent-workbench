package sales_agent.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import sales_agent.entity.FollowUpEntity;

import java.util.List;
import java.util.Optional;

@Mapper
public interface FollowUpMapper {

    @Insert("""
            INSERT INTO customer_follow_ups
                (customer_id, channel, content, result, next_follow_up_at)
            VALUES
                (#{customerId}, #{channel}, #{content}, #{result}, #{nextFollowUpAt})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(FollowUpEntity followUp);

    @Select("""
            SELECT id, customer_id, channel, content, result, next_follow_up_at, created_at
            FROM customer_follow_ups
            WHERE id = #{id}
            """)
    Optional<FollowUpEntity> findById(Long id);

    @Select("""
            SELECT id, customer_id, channel, content, result, next_follow_up_at, created_at
            FROM customer_follow_ups
            WHERE customer_id = #{customerId}
            ORDER BY created_at DESC, id DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<FollowUpEntity> findPageByCustomerId(
            @Param("customerId") Long customerId,
            @Param("offset") long offset,
            @Param("limit") int limit
    );

    @Select("SELECT COUNT(*) FROM customer_follow_ups WHERE customer_id = #{customerId}")
    long countByCustomerId(Long customerId);
}
