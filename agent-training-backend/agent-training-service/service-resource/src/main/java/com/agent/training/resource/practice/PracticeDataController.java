package com.agent.training.resource.practice;

import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.resource.client.PracticeDataClient.Query;
import com.agent.training.resource.client.PracticeDataClient.Receipt;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PracticeDataController {
    private final PracticeCatalog catalog;

    @PostMapping("/internal/practice-data/lookup")
    public Receipt fetch(@RequestBody Query query) {
        if (!"agent-service-lab".equals(RequestIdentity.current().serviceName()))
            throw new BusinessException(403, "仅运行服务可查询工具数据");
        return catalog.lookup(query);
    }

    @RequireTeacher
    @GetMapping("/api/knowledge/practice-data")
    public List<PracticeCatalog.Row> entries() {
        return catalog.entries(RequestIdentity.current());
    }

    @RequireTeacher
    @PutMapping("/api/knowledge/practice-data")
    public long save(@RequestBody PracticeCatalog.Edit data) {
        return catalog.save(RequestIdentity.current(),data);
    }

    @RequireTeacher
    @PostMapping("/api/knowledge/practice-data/lookup")
    public Receipt preview(@RequestBody Query query) {
        return catalog.lookup(query);
    }
}
