package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 用仓库 Skill 的确定性生成器把 AI 教学计划编译为任务配置。 */
@Slf4j
@Service
public class TaskAiSkillCompiler {
    private static final String SCRIPT = "task-ai/build_task.py";
    private static final int MAX_CONCURRENT = 2;
    private static final int MAX_PLAN_BYTES = 1024 * 1024;
    private static final int MAX_RESULT_BYTES = 4 * 1024 * 1024;
    private static final long TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final Set<String> PROCESS_ENVIRONMENT = Set.of(
            "PATH", "PATHEXT", "SYSTEMROOT", "SYSTEMDRIVE", "WINDIR", "TEMP", "TMP", "TMPDIR");

    private final ObjectMapper mapper;
    private final String python;
    private final Semaphore slots = new Semaphore(MAX_CONCURRENT);
    private final ExecutorService pipes = Executors.newFixedThreadPool(MAX_CONCURRENT * 2, task -> {
        Thread thread = new Thread(task, "task-ai-compiler-io");
        thread.setDaemon(true);
        return thread;
    });

    public TaskAiSkillCompiler(ObjectMapper mapper, @Value("${TASK_AI_PYTHON:}") String python) {
        this.mapper = mapper;
        this.python = python.isBlank() ? defaultPython() : python.strip();
    }

    public JsonNode compile(JsonNode plan) {
        if (plan == null || !plan.isObject() || plan.size() != 2
                || !plan.path("dsl").isObject() || !plan.path("recipe").isObject()) {
            throw invalidPlan();
        }
        if (!slots.tryAcquire()) {
            throw new BusinessException(503, "任务配置生成器繁忙，请稍后再试");
        }

        Path script = null;
        Process process = null;
        Future<?> stdin = null;
        Future<byte[]> stdout = null;
        try {
            byte[] request = mapper.writeValueAsBytes(plan);
            if (request.length > MAX_PLAN_BYTES) {
                throw new BusinessException("bad_task_ai_plan", "生成的教学计划过大，请缩小任务范围后重试");
            }

            // 磁盘只暂存随服务发布的脚本，计划及配置始终通过管道传输。
            script = Files.createTempFile("task-ai-compiler-", ".py");
            try (var source = new ClassPathResource(SCRIPT).getInputStream();
                 var destination = Files.newOutputStream(script)) {
                source.transferTo(destination);
            }
            ProcessBuilder builder = new ProcessBuilder(python, "-I", "-S", "-X", "utf8", script.toString(), "--stdin");
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            builder.environment().keySet().removeIf(key -> !PROCESS_ENVIRONMENT.contains(key.toUpperCase(Locale.ROOT)));

            long deadline = System.nanoTime() + TIMEOUT_NANOS;
            process = builder.start();
            Process worker = process;
            // 同时读写两个管道，避免其中一端写满后阻塞另一端。
            stdin = pipes.submit(() -> {
                try (var input = worker.getOutputStream()) {
                    input.write(request);
                }
                return null;
            });
            stdout = pipes.submit(() -> {
                try (var output = worker.getInputStream()) {
                    byte[] result = output.readNBytes(MAX_RESULT_BYTES + 1);
                    if (result.length > MAX_RESULT_BYTES) {
                        throw new IOException("Task compiler output exceeds limit");
                    }
                    return result;
                }
            });

            byte[] response = stdout.get(remaining(deadline), TimeUnit.NANOSECONDS);
            if (!process.waitFor(remaining(deadline), TimeUnit.NANOSECONDS)) {
                throw new TimeoutException();
            }
            if (process.exitValue() == 2) {
                throw invalidPlan();
            }
            if (process.exitValue() != 0) {
                log.warn("任务配置生成器退出异常，退出码 {}", process.exitValue());
                throw unavailable();
            }
            stdin.get(remaining(deadline), TimeUnit.NANOSECONDS);
            JsonNode compiled = mapper.readerFor(JsonNode.class)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(response);
            if (compiled == null || !compiled.isObject()) {
                throw unavailable();
            }
            return compiled;
        } catch (TimeoutException error) {
            throw new BusinessException(503, "任务配置生成超时，请稍后再试");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException | ExecutionException | RejectedExecutionException error) {
            // 解析异常可能包含原始 JSON，日志只保留异常类型。
            log.warn("任务配置生成器调用失败，异常类型 {}", error.getClass().getSimpleName());
            throw unavailable();
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            if (stdin != null) {
                stdin.cancel(true);
            }
            if (stdout != null) {
                stdout.cancel(true);
            }
            deleteScript(script);
            slots.release();
        }
    }

    private static long remaining(long deadline) {
        return Math.max(0, deadline - System.nanoTime());
    }

    private static String defaultPython() {
        return System.getProperty("os.name", "").startsWith("Windows") ? "python" : "python3";
    }

    private static void deleteScript(Path script) {
        if (script != null) {
            try {
                Files.deleteIfExists(script);
            } catch (IOException error) {
                log.warn("任务配置生成器临时脚本清理失败，异常类型 {}", error.getClass().getSimpleName());
            }
        }
    }

    private static BusinessException invalidPlan() {
        return new BusinessException("bad_task_ai_plan", "AI 生成的教学计划未通过检查，请简化需求后重新生成");
    }

    private static BusinessException unavailable() {
        return new BusinessException(503, "任务配置生成器不可用，请检查 Python 运行环境后重试");
    }

    @PreDestroy
    void stop() {
        pipes.shutdownNow();
    }
}
