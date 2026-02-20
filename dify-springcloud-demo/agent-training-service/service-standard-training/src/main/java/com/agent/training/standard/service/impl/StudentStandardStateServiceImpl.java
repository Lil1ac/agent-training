package com.agent.training.standard.service.impl;

import com.agent.training.standard.entity.StudentStandardState;
import com.agent.training.standard.mapper.StudentStandardStateMapper;
import com.agent.training.standard.service.StudentStandardStateService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

@Service
public class StudentStandardStateServiceImpl extends ServiceImpl<StudentStandardStateMapper, StudentStandardState>
        implements StudentStandardStateService {
}

