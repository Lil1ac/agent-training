package com.agent.training.lab.common.progress.mapper;

import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.util.UUID;

@Mapper
public interface StudentTaskProgressMapper extends BaseMapper<StudentTaskProgress> {

    @Update("UPDATE student_workflow SET graph_data = #{graphData,typeHandler=com.agent.training.common.handler.StringToJsonbTypeHandler} WHERE deleted = 0 AND id = #{id}")
    int updateGraphData(@Param("id") UUID id, @Param("graphData") String graphData);

    @Update("UPDATE student_workflow SET graph_data = #{graphData,typeHandler=com.agent.training.common.handler.StringToJsonbTypeHandler}, status = #{status} WHERE deleted = 0 AND id = #{id}")
    int updateGraphDataAndStatus(@Param("id") UUID id, @Param("graphData") String graphData, @Param("status") String status);

    @Update("UPDATE student_workflow SET completed_steps = #{completedSteps,typeHandler=com.agent.training.common.handler.StringToJsonbTypeHandler} WHERE deleted = 0 AND id = #{id}")
    int updateCompletedSteps(@Param("id") UUID id, @Param("completedSteps") String completedSteps);

    @Update("UPDATE student_workflow SET graph_data = #{graphData,typeHandler=com.agent.training.common.handler.StringToJsonbTypeHandler}, completed_steps = #{completedSteps,typeHandler=com.agent.training.common.handler.StringToJsonbTypeHandler}, current_step_index = #{currentStepIndex}, protocol_version = #{protocolVersion}, status = #{status} WHERE deleted = 0 AND id = #{id}")
    int resetForStandard(@Param("id") UUID id,
                         @Param("graphData") String graphData,
                         @Param("completedSteps") String completedSteps,
                         @Param("currentStepIndex") Integer currentStepIndex,
                         @Param("protocolVersion") String protocolVersion,
                         @Param("status") String status);
}
