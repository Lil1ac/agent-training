package com.agent.training.lab.exam;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.task.client.TaskClient;

import jakarta.servlet.http.*;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.*;
import org.springframework.web.servlet.config.annotation.*;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Configuration
@RequiredArgsConstructor
public class ExamWorkspaceWeb implements WebMvcConfigurer {
    // Feign 子上下文依赖 MVC 完成初始化，在处理请求时才解析服务。
    private final ObjectProvider<ExamRuntime> runtimes;
    private final ObjectProvider<TaskClient> tasks;
    private final JdbcTemplate db;
    private static final Set<String> WORK_ACTIONS =
            Set.of(
                    "view",
                    "workflow",
                    "step/validate",
                    "step/complete",
                    "submit",
                    "execute/stream",
                    "execute/chat/stream",
                    "execute",
                    "run/upload-file",
                    "app-info",
                    "evaluation",
                    "reset");

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(
                        new HandlerInterceptor() {
                            @Override
                            public boolean preHandle(
                                    HttpServletRequest request,
                                    HttpServletResponse response,
                                    Object handler) {
                                @SuppressWarnings("unchecked")
                                var vars =
                                        (Map<String, String>)
                                                request.getAttribute(
                                                        HandlerMapping
                                                                .URI_TEMPLATE_VARIABLES_ATTRIBUTE);
                                if (vars == null) return true;
                                var who = RequestIdentity.current();
                                if (vars.containsKey("examId") && vars.containsKey("examTaskId")) {
                                    String path = request.getRequestURI();
                                    if (!path.contains("/standard/")) throw ExamRuntime.denied();
                                    String action =
                                            path.substring(path.lastIndexOf("/standard/") + 10);
                                    if (!WORK_ACTIONS.contains(action)) throw ExamRuntime.denied();
                                    UUID exam = UUID.fromString(vars.get("examId")),
                                            task = UUID.fromString(vars.get("examTaskId"));
                                    boolean write =
                                            !"GET".equals(request.getMethod())
                                                    && !"submit".equals(action);
                                    var runtime = runtimes.getObject();
                                    UUID version =
                                            runtime.workspaceVersion(
                                                    runtime.access(exam, who),
                                                    who.self(null),
                                                    task,
                                                    write);
                                    request.setAttribute(
                                            ExamWorkspace.ATTRIBUTE,
                                            new ExamWorkspace(
                                                    exam,
                                                    who.userId(),
                                                    tasks.getObject()
                                                            .getTaskVersion(task, version)));
                                } else if (vars.containsKey("submittedRunId") && !who.isAdmin()) {
                                    // 同一答卷详情与自动评测重试接口由常规实训和考试共享，只授权考试的负责教师。
                                    var owners =
                                            db.queryForList(
                                                    "SELECT e.owner_id FROM lab_exam_answer a JOIN"
                                                        + " lab_exam e ON e.id=a.exam_id WHERE"
                                                        + " a.submitted_run_id=?",
                                                    UUID.class,
                                                    UUID.fromString(vars.get("submittedRunId")));
                                    if (!owners.isEmpty()
                                            && (!who.isTeacher()
                                                    || !who.userId().equals(owners.get(0))))
                                        throw ExamRuntime.denied();
                                }
                                return true;
                            }
                        })
                .addPathPatterns(
                        "/api/lab/exams/*/work/**",
                        "/api/lab/tests/*/work/**",
                        "/api/lab/submissions/*",
                        "/api/lab/submissions/*/**")
                .order(1000);
    }
}
