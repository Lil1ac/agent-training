package com.agent.training.lab.common.progress;

import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.mapper.StudentTaskProgressMapper;
import com.agent.training.lab.common.progress.service.impl.StudentTaskProgressServiceImpl;
import com.agent.training.task.client.TaskClient;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.type.ObjectTypeHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StudentTaskProgressServiceImplTest {

    private StudentTaskProgressMapper mapper;
    private StudentTaskProgressServiceImpl service;

    @BeforeEach
    void setUp() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.getTypeHandlerRegistry().register(UUID.class, ObjectTypeHandler.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), StudentTaskProgress.class);
        mapper = mock(StudentTaskProgressMapper.class);
        service = new StudentTaskProgressServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "taskClient", mock(TaskClient.class));
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(service, "protocolReader",
                new com.agent.training.lab.common.step.StandardStepProtocolReader(new ObjectMapper()));
        when(mapper.update(isNull(), any(Wrapper.class))).thenReturn(1);
    }

    @Test
    void updateStatusUsesFieldOnlyUpdateWithoutLoadingRow() {
        UUID progressId = UUID.randomUUID();

        service.updateStatus(progressId, TaskProgressStatus.IN_PROGRESS);

        verify(mapper, never()).selectById(progressId);
        ArgumentCaptor<Wrapper<StudentTaskProgress>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).update(isNull(), wrapperCaptor.capture());
        assertThat(wrapperCaptor.getValue().getSqlSet()).contains("status");
    }

    @Test
    void saveGraphByIdUsesFieldOnlyUpdateWithoutLoadingRow() {
        UUID progressId = UUID.randomUUID();

        service.saveGraph(progressId, "{\"nodes\":[]}");

        verify(mapper, never()).selectById(progressId);
        verify(mapper, never()).update(isNull(), any(Wrapper.class));
        verify(mapper).updateGraphData(progressId, "{\"nodes\":[]}");
    }
}
