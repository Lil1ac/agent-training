package com.agent.training.dify.mapper;

import com.agent.training.dify.model.WorkflowModelCatalog.Selection;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface WorkflowModelDefaultMapper {
    @Select("SELECT provider, model FROM workflow_model_default WHERE model_type = #{type}")
    Selection get(@Param("type") String type);

    /** 单条 upsert 保证并发保存时始终写入同一组模型和供应商。 */
    @Insert("""
            INSERT INTO workflow_model_default (model_type, provider, model)
            VALUES (#{type}, #{provider}, #{model})
            ON CONFLICT (model_type) DO UPDATE
            SET provider = EXCLUDED.provider, model = EXCLUDED.model
            """)
    void upsert(@Param("type") String type, @Param("provider") String provider, @Param("model") String model);
}
