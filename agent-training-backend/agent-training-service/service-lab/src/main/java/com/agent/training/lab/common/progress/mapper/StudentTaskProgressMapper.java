package com.agent.training.lab.common.progress.mapper;

import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.UUID;

@Mapper
public interface StudentTaskProgressMapper extends BaseMapper<StudentTaskProgress> {

    @Insert("""
            INSERT INTO student_workflow (id, user_id, task_id, mode, graph_data, completed_steps,
                name, status, current_step_index, protocol_version, task_version_id, exam_id, deleted)
            VALUES (#{id}, #{userId}, #{taskId}, #{mode}, CAST(#{graphData} AS jsonb),
                CAST(#{completedSteps} AS jsonb), #{name}, #{status}, #{currentStepIndex}, #{protocolVersion}, #{taskVersionId}, #{examId}, 0)
            ON CONFLICT (user_id, task_id, mode, exam_id) WHERE deleted = 0 DO NOTHING
            """)
    int insertIfAbsent(StudentTaskProgress progress);

    @Update("UPDATE student_workflow SET graph_data = #{graphData,typeHandler=com.agent.training.common.handler.StringToJsonbTypeHandler} WHERE deleted = 0 AND id = #{id}")
    int updateGraphData(@Param("id") UUID id, @Param("graphData") String graphData);

    @Update("""
            UPDATE student_workflow SET graph_data = CAST(#{graphData} AS jsonb), updated_at = CURRENT_TIMESTAMP,
                status = CASE WHEN status IS NULL OR status = 'NOT_STARTED' THEN 'IN_PROGRESS' ELSE status END
            WHERE deleted = 0 AND id = #{id}
            """)
    int saveActiveGraph(@Param("id") UUID id, @Param("graphData") String graphData);

    @Update("UPDATE student_workflow SET completed_steps = #{completedSteps,typeHandler=com.agent.training.common.handler.StringToJsonbTypeHandler} WHERE deleted = 0 AND id = #{id}")
    int updateCompletedSteps(@Param("id") UUID id, @Param("completedSteps") String completedSteps);

    @Update("""
            UPDATE student_workflow SET graph_data = CAST(#{graphData} AS jsonb),
                completed_steps = CAST(#{completedSteps} AS jsonb), current_step_index = #{currentStepIndex},
                protocol_version = #{protocolVersion}, task_version_id = #{taskVersionId}, status = #{status}, graph_revision = graph_revision + 1,
                replay_floor = graph_revision + 1, last_run_id = NULL, submitted_run_id = NULL, updated_at = CURRENT_TIMESTAMP
            WHERE deleted = 0 AND id = #{id}
            """)
    int resetForStandard(@Param("id") UUID id,
                         @Param("graphData") String graphData,
                         @Param("completedSteps") String completedSteps,
                         @Param("currentStepIndex") Integer currentStepIndex,
                         @Param("protocolVersion") String protocolVersion,
                         @Param("status") String status, @Param("taskVersionId") UUID taskVersionId);

    @Update("""
            UPDATE student_workflow SET status = 'SUBMITTED', submitted_run_id = #{runId},
                updated_at = CURRENT_TIMESTAMP
            WHERE deleted = 0 AND id = #{id} AND status = 'IN_PROGRESS' AND graph_revision = #{revision}
            """)
    int markSubmitted(@Param("id") UUID id, @Param("revision") long revision, @Param("runId") UUID runId);
}
