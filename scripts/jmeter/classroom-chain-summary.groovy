import groovy.json.JsonOutput
import groovy.json.JsonSlurper

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.util.concurrent.TimeUnit

def samples = props.get('classroom.samples').values().sort { it.thread }
int expected = vars.get('students') as int
def sent = samples.collect { it.sent_ms }.findAll { it != null }
def p95 = { List measurements ->
    def values = measurements.findAll { it != null }.sort()
    values ? values[(int) Math.ceil(values.size() * 0.95) - 1] : null
}

// 原始响应可能含教学内容。默认保存在忽略目录中，并使用请求 ID 关联，避免覆盖前一轮。
def responses = props.remove('classroom.responses')
samples.each { sample ->
    if (responses.containsKey(sample.thread)) {
        try {
            def directory = Paths.get(props.getProperty('raw_response_dir', '.cache/jmeter/raw-responses'))
            Files.createDirectories(directory)
            def suffix = sample.http_status == 200 ? 'sse' : 'txt'
            def file = directory.resolve("${sample.request_id}.${suffix}")
            Files.writeString(file, responses.get(sample.thread), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW)
            sample.raw_response_file = file.toString()
        } catch (Exception ex) {
            sample.raw_response_save_error = ex.class.simpleName
        }
    }
}

def postgres = vars.get('postgres_container')?.trim()
Map database = [:]
if (postgres) {
    // 只在全部 SSE 结束后批量读库，避免对本轮受理与排队测量产生干扰。
    def requestIds = samples.findAll { it.request_id }.collect { "'${UUID.fromString(it.request_id)}'::uuid" }
    String filter = requestIds ? "r.request_id IN (${requestIds.join(',')})" : 'false'
    String statement = """
        SELECT json_build_object(
            'max_active', (SELECT max_active FROM lab_run_queue_control WHERE id=1),
            'max_waiting', (SELECT max_waiting FROM lab_run_queue_control WHERE id=1),
            'runs', COALESCE((SELECT json_agg(row_to_json(runs)) FROM (
                SELECT r.request_id, r.id AS run_id, r.status, r.dispatch_attempts,
                       round(extract(epoch FROM (r.dispatched_at - r.created_at)) * 1000, 2) AS queue_ms,
                       r.terminal_event->>'code' AS terminal_code,
                       r.audit_delivered_at IS NOT NULL AND t.id IS NOT NULL AS audited
                FROM lab_workflow_run r LEFT JOIN execution_trace t ON t.id=r.id
                WHERE ${filter}
            ) runs), '[]'::json));
    """
    def readDatabase = {
        Process process = new ProcessBuilder('docker', 'exec', '-i', postgres, 'psql', '-XAtq', '-U', 'postgres',
                '-d', 'verification', '-v', 'ON_ERROR_STOP=1').redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            process.outputStream.withWriter(StandardCharsets.UTF_8.name()) { it << statement }
            // 读取结果与等待退出并行，避免较大批次填满进程输出管道。
            def output = java.util.concurrent.CompletableFuture.supplyAsync {
                process.inputStream.withCloseable { it.getText(StandardCharsets.UTF_8.name()) }
            }
            if (!process.waitFor(8, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw new IllegalStateException('队列对账查询失败或超时')
            }
            new JsonSlurper().parseText(output.get(2, TimeUnit.SECONDS)) as Map
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly()
            }
        }
    }
    // SSE 终态可能先于异步审计。等待其确认，再把审计缺失和终态差异写入报告。
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
    while (true) {
        database = readDatabase()
        if (database.runs.every { it.status != 'SUCCEEDED' || it.audited } || System.nanoTime() >= deadline) {
            break
        }
        Thread.sleep(500)
    }
    def byRequest = database.runs.collectEntries { [(it.request_id): it] }
    samples.each { sample -> sample.database = byRequest.get(sample.request_id) }
}

int limit = vars.get('execution_limit') as int
def startedRuns = samples.findAll { it.workflow_started_ms != null && it.database?.queue_ms != null }
def success = samples.findAll { it.outcome == 'succeeded' }
def summary = [
        execution_limit: limit,
        database_execution_limit: database.max_active,
        database_waiting_limit: database.max_waiting,
        expected_students: expected,
        ready_students: props.get('classroom.students').size(),
        submitted_students: sent.size(),
        send_span_ms: sent ? sent.max() - sent.min() : null,
        outcomes: samples.countBy { it.outcome },
        succeeded_students: success.size(),
        queue_timeout_students: samples.count { it.outcome == 'queue_timeout' },
        model_rate_limited_students: samples.count { it.model_rate_limited },
        raw_responses_saved: samples.count { it.raw_response_file },
        raw_response_save_failures: samples.count { it.raw_response_save_error },
        receipt_p95_ms: p95(samples.collect { it.receipt_ms }),
        workflow_started_p95_ms: p95(samples.collect { it.workflow_started_ms }),
        queue_samples: startedRuns.size(),
        queue_p95_ms: p95(startedRuns.collect { it.database.queue_ms }),
        engine_p95_ms: p95(samples.collect { it.engine_ms }),
        successful_completion_p95_ms: p95(success.collect { it.terminal_ms }),
        database_succeeded_students: postgres ? samples.count { it.database?.status == 'SUCCEEDED' } : null,
        database_queue_timeout_students: postgres ? samples.count { it.database?.terminal_code == 'run_queue_timeout' } : null,
        audited_successes: postgres ? success.count { it.database?.audited } : null,
        samples: samples
]

// 回执与引擎启动事件经过 SSE 中继。真实排队耗时通过运行单时间戳对账。
def output = Paths.get(vars.get('summary_output')).toAbsolutePath()
Files.createDirectories(output.parent)
String json = JsonOutput.prettyPrint(JsonOutput.toJson(summary))
Files.writeString(output, json + '\n', StandardCharsets.UTF_8)
props.remove('classroom.students')
boolean complete = samples.size() == expected && sent.size() == expected
if (postgres) {
    complete &= database.max_active == limit && summary.database_succeeded_students == success.size() &&
            summary.database_queue_timeout_students == summary.queue_timeout_students && summary.audited_successes == success.size()
}
complete &= summary.raw_response_save_failures == 0
SampleResult.setSuccessful(complete)
SampleResult.setResponseCode(complete ? '200' : 'INCOMPLETE_BATCH')
SampleResult.setResponseMessage('Workflow run summary: ' + output)
