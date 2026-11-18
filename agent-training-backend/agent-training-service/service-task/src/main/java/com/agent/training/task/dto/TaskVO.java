package com.agent.training.task.dto;

/** 教师编辑视图与任务读取契约共用字段，避免两份字段清单长期漂移。 */
@io.github.linpeilie.annotations.AutoMappers({
    @io.github.linpeilie.annotations.AutoMapper(target = TaskDTO.class),
    @io.github.linpeilie.annotations.AutoMapper(target = TaskListDTO.class, reverseConvertGenerate = false)
})
public class TaskVO extends TaskDTO {}
