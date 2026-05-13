package com.agent.training.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.agent.training.task.entity.TaskRepository;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.UUID;

/**
 * 任务仓库Mapper接口
 */
@Mapper
public interface TaskRepositoryMapper extends BaseMapper<TaskRepository> {

    @Update("""
            <script>
            UPDATE task_repository AS t
            SET sort_order = v.sort_order,
                updated_at = CURRENT_TIMESTAMP
            FROM (VALUES
                <foreach collection='items' item='item' separator=','>
                    (#{item.id}::uuid, #{item.sortOrder}::integer)
                </foreach>
            ) AS v(id, sort_order)
            WHERE t.id = v.id
              AND t.deleted = 0
            </script>
            """)
    int batchUpdateSortOrder(@Param("items") List<SortOrderUpdate> items);

    record SortOrderUpdate(UUID id, int sortOrder) {
    }
}
