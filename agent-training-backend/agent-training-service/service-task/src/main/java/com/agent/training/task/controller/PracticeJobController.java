package com.agent.training.task.controller;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.task.service.PracticeJobs;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequireTeacher
@RequiredArgsConstructor
@RequestMapping("/api/task/manage/practice/jobs")
public class PracticeJobController {
    private final PracticeJobs jobs;

    @PostMapping
    @Audited(action = "start_practice_jobs", summary = "提交出题或后台试评")
    public List<PracticeJobs.Job> submit(@RequestBody PracticeJobs.Request request) {
        return jobs.submit(RequestIdentity.current().self(null), request);
    }

    @GetMapping
    public ResponseEntity<List<PracticeJobs.Job>> list(@RequestParam(required = false) UUID taskId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(jobs.list(RequestIdentity.current().self(null), taskId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PracticeJobs.Report> detail(@PathVariable UUID id) {
        // 报告含隐藏用例的执行结果，切换账号后不能从浏览器或网关缓存读取。
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(jobs.detail(RequestIdentity.current().self(null), id));
    }

    @PostMapping("/{id}/stop")
    @Audited(action = "stop_practice_job", targetIdParam = "id", summary = "停止后台出题试评")
    public PracticeJobs.Job stop(@PathVariable UUID id) {
        return jobs.stop(RequestIdentity.current().self(null), id);
    }

    @PostMapping("/{id}/resume")
    @Audited(action = "resume_practice_job", targetIdParam = "id", summary = "继续后台出题试评")
    public PracticeJobs.Job resume(@PathVariable UUID id) {
        return jobs.resume(RequestIdentity.current().self(null), id);
    }
}
