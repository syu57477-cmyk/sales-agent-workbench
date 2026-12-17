package sales_agent.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;
import sales_agent.entity.CustomerEntity;

import java.util.List;
import java.util.Optional;

@Mapper
public interface CustomerMapper {

    @Insert("""
            INSERT INTO customers (name, email, phone, intention_level)
            VALUES (#{name}, #{email}, #{phone}, #{intentionLevel})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(CustomerEntity customer);

    @Select("""
            SELECT id, name, email, phone, intention_level, created_at
            FROM customers
            WHERE id = #{id}
            """)
    Optional<CustomerEntity> findById(Long id);

    @Select("""
            SELECT id, name, email, phone, intention_level, created_at
            FROM customers
            WHERE LOWER(name) = LOWER(#{name})
            ORDER BY id
            """)
    List<CustomerEntity> findByName(String name);

    @Select("""
            SELECT id, name, email, phone, intention_level, created_at
            FROM customers
            ORDER BY id
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<CustomerEntity> findPage(@Param("offset") long offset, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM customers")
    long countAll();

    @Update("""
            UPDATE customers
            SET name = #{name},
                email = #{email},
                phone = #{phone},
                intention_level = #{intentionLevel}
            WHERE id = #{id}
            """)
    int update(CustomerEntity customer);

    @Delete("DELETE FROM customers WHERE id = #{id}")
    int deleteById(Long id);

}
