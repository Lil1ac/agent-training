package com.agent.training.lab.standard.service.impl;

import com.agent.training.lab.standard.entity.StudentStandardState;
import com.agent.training.lab.standard.mapper.StudentStandardStateMapper;
import com.agent.training.lab.standard.service.StudentStandardStateService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

@Service
public class StudentStandardStateServiceImpl extends ServiceImpl<StudentStandardStateMapper, StudentStandardState>
        implements StudentStandardStateService {
}

