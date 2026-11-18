import groovy.json.JsonOutput
import groovy.json.JsonSlurper

import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

def students = props.get('classroom.students')
def samples = props.get('classroom.samples')
int thread = ctx.getThreadNum()
def student = students.get(thread)
def sample = [thread: thread, outcome: 'setup_failed', model_rate_limited: false, llm_succeeded: false]
samples.put(thread, sample)

// 准备不完整时不发出部分批次，避免把少于 30 人的结果用于对照。
int expected = ctx.getThreadGroup().getNumThreads()
if (students.size() != expected || students.values().collect { it.userId }.toSet().size() != expected) {
    SampleResult.setSuccessful(false)
    SampleResult.setResponseCode('SETUP_FAILED')
    SampleResult.setResponseMessage('学生准备未齐或账号重复')
    return
}

def slurper = new JsonSlurper()
def queueOutcomes = [run_queue_timeout: 'queue_timeout', run_queue_full: 'queue_full',
                     runtime_busy: 'runtime_busy', workflow_running: 'already_running']
def rateLimit = ~/(?i)\b429\b|too[ _-]*many[ _-]*requests|rate[ _-]*limit|throttl|请求频率|限流/
def classifyError = { Map envelope, Map data, String event ->
    Map error = envelope.error instanceof Map ? envelope.error : [:]
    String code = (envelope.code ?: data.code ?: error.code ?: '') as String
    if (code ==~ /[A-Za-z0-9_-]{1,80}/) {
        sample.error_code = code
    }
    // HTTP 层的 429 单独记录。模型限流只根据引擎事件中的错误字段判断。
    if (event in ['node_retry', 'node_finished', 'workflow_finished', 'error'] && !queueOutcomes.containsKey(code)) {
        def messages = [data.error, data.error_type, data.message, error.message, envelope.message, code]
        sample.model_rate_limited |= messages.any { value -> value instanceof CharSequence && (value =~ rateLimit).find() }
    }
    queueOutcomes.get(code)
}

def requestId = UUID.randomUUID().toString()
def body = [userId: student.userId, taskId: student.taskId, requestId: requestId, inputs: student.inputs]
if (student.query) {
    body.query = student.query
}
sample.request_id = requestId
sample.outcome = 'transport_error'
// 保留客户端收到的正文，等整批执行结束再落盘，避免磁盘写入影响本轮计时。
def responseBody = new StringBuilder()
HttpURLConnection connection = null
try {
    def base = "${vars.get('protocol')}://${vars.get('host')}:${vars.get('port')}${vars.get('api_prefix')}"
    connection = (HttpURLConnection) new URI("${base}/lab/${student.mode}/execute/stream").toURL().openConnection()
    connection.setRequestMethod('POST')
    connection.setConnectTimeout(15000)
    connection.setReadTimeout(240000)
    connection.setDoOutput(true)
    connection.setRequestProperty('Content-Type', 'application/json')
    connection.setRequestProperty('Accept', 'text/event-stream')
    connection.setRequestProperty('Authorization', "Bearer ${student.token}")
    byte[] bytes = JsonOutput.toJson(body).getBytes(StandardCharsets.UTF_8)
    connection.setFixedLengthStreamingMode(bytes.length)

    // 使用单调时钟记录各事件抵达客户端的时间。同步计时器在本采样器之前放行。
    long started = System.nanoTime()
    sample.sent_ms = TimeUnit.NANOSECONDS.toMillis(started)
    def elapsed = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) }
    connection.outputStream.withCloseable { it.write(bytes) }
    int status = connection.responseCode
    sample.http_status = status
    if (status != 200) {
        String text = connection.errorStream?.withCloseable { it.getText(StandardCharsets.UTF_8.name()) } ?: ''
        responseBody.append(text)
        def error = text.startsWith('{') ? slurper.parseText(text) : [:]
        sample.outcome = classifyError(error, [:], null) ?: (status == 429 ? 'http_429' : 'http_error')
        sample.terminal_ms = elapsed()
        return
    }

    def handleFrame = { String name, String payload ->
        def frame = slurper.parseText(payload)
        String event = frame.event ?: name
        Map data = frame.data instanceof Map ? frame.data : [:]
        long received = elapsed()
        switch (event) {
            case 'run_receipt':
                if (data.runId && sample.receipt_ms == null) {
                    sample.run_id = data.runId
                    sample.receipt_ms = received
                    SampleResult.setLatency(received)
                }
                break
            case 'workflow_started':
                if (sample.workflow_started_ms == null) {
                    sample.workflow_started_ms = received
                }
                break
            case 'node_retry':
            case 'node_finished':
                classifyError(frame, data, event)
                sample.llm_succeeded |= data.node_type == 'llm' && data.status == 'succeeded'
                break
            case 'workflow_finished':
                classifyError(frame, data, event)
                sample.terminal_ms = received
                sample.engine_ms = data.elapsed_time instanceof Number ? Math.round(data.elapsed_time * 1000d) : null
                sample.total_tokens = data.total_tokens
                sample.outcome = data.status == 'succeeded' ? 'succeeded' : (data.status == 'stopped' ? 'stopped' : 'run_failed')
                break
            case 'error':
                sample.terminal_ms = received
                sample.outcome = classifyError(frame, data, event) ?: 'run_failed'
                break
        }
        sample.terminal_ms != null
    }

    sample.outcome = 'missing_terminal'
    connection.inputStream.withReader(StandardCharsets.UTF_8.name()) { reader ->
        String eventName = null
        def dataLines = []
        String line
        boolean finished = false
        while (!finished && (line = reader.readLine()) != null) {
            responseBody.append(line).append('\n')
            if (line.isEmpty()) {
                finished = !dataLines.isEmpty() && handleFrame(eventName, dataLines.join('\n'))
                eventName = null
                dataLines.clear()
            } else if (line.startsWith('event:')) {
                eventName = line.substring(6).trim()
            } else if (line.startsWith('data:')) {
                dataLines.add(line.substring(5).stripLeading())
            }
        }
    }
} catch (SocketTimeoutException ignored) {
    sample.outcome = 'socket_timeout'
} catch (Exception ex) {
    sample.outcome = 'transport_error'
    log.warn('执行线程 {} 读取失败：{}', thread, ex.class.simpleName)
} finally {
    connection?.disconnect()
    if (sample.http_status != null) {
        props.get('classroom.responses').put(thread, responseBody.toString())
    }
    SampleResult.setSuccessful(sample.outcome == 'succeeded')
    SampleResult.setResponseCode(sample.http_status?.toString() ?: 'NO_RESPONSE')
    SampleResult.setResponseMessage(sample.outcome)
    SampleResult.setResponseData(JsonOutput.toJson(sample), StandardCharsets.UTF_8.name())
}
