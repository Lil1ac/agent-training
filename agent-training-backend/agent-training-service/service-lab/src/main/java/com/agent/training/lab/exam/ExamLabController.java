package com.agent.training.lab.exam;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.model.PageResult;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping({"/api/lab/tests/{id}", "/api/lab/exams/{id}"})
@RequiredArgsConstructor
public class ExamLabController {
    private final ExamRuntime exams;
    private final ExamBoardService boards;

    @GetMapping
    public ExamRuntime.Paper paper(@PathVariable UUID id) {
        var who = RequestIdentity.current();
        return exams.paper(exams.access(id, who), who.self(null));
    }

    @PostMapping("/join")
    public int join(@PathVariable UUID id) {
        return exams.join(id, RequestIdentity.current());
    }

    @GetMapping("/board")
    public ExamBoardService.Board board(@PathVariable UUID id) {
        var who = RequestIdentity.current();
        var board = boards.read(id, who);
        if (board != null) return board;
        // 首次访问须从 Task 安装考场。在排行榜的只读事务之外进行服务间调用。
        exams.access(id, who);
        return boards.read(id, who);
    }

    @GetMapping("/submissions")
    public PageResult<ExamRuntime.ScriptRow> submissions(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "25") int size) {
        return exams.submissions(exams.access(id, RequestIdentity.current()), page, size);
    }

    @PostMapping("/submissions/{run}/retry")
    public void retry(@PathVariable UUID id, @PathVariable UUID run) {
        exams.retryIncomplete(exams.access(id, RequestIdentity.current()), run);
    }

    @PostMapping("/finalize")
    public void finalizeExam(@PathVariable UUID id) {
        exams.finalizeExam(exams.access(id, RequestIdentity.current()));
    }
}
