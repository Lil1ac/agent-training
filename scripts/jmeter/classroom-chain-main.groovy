import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.URL
import java.nio.charset.StandardCharsets

def slurper = new JsonSlurper()

def readCfg = { String key, String defaultValue = '' ->
    def value = vars.get(key)
    if (value == null || value.toString().trim().isEmpty()) {
        return defaultValue
    }
    return value.toString()
}

def incProp = { String key, long delta = 1L ->
    synchronized (props) {
        long current = (props.get(key) ?: '0') as long
        long next = current + delta
        props.put(key, Long.toString(next))
        next
    }
}

def addProp = { String key, long delta ->
    synchronized (props) {
        long current = (props.get(key) ?: '0') as long
        props.put(key, Long.toString(current + delta))
    }
}

def maxProp = { String key, long candidate ->
    synchronized (props) {
        long current = (props.get(key) ?: '0') as long
        if (candidate > current) {
            props.put(key, Long.toString(candidate))
        }
    }
}

def parseJsonText = { String raw, Object fallback ->
    if (raw == null || raw.trim().isEmpty()) {
        return fallback
    }
    return slurper.parseText(raw)
}

def request = { String method, String path, String bearerToken = null, String xUserId = null, Object body = null ->
    def protocol = readCfg('protocol', 'http')
    def host = readCfg('host', 'localhost')
    def port = readCfg('port', '8080')
    def apiPrefix = readCfg('api_prefix', '/api')
    HttpURLConnection conn = (HttpURLConnection) new URL("${protocol}://${host}:${port}${apiPrefix}${path}").openConnection()
    conn.setRequestMethod(method)
    conn.setConnectTimeout(15000)
    conn.setReadTimeout(15000)
    conn.setRequestProperty('Accept', 'application/json')
    if (bearerToken != null && !bearerToken.isBlank()) {
        conn.setRequestProperty('Authorization', "Bearer ${bearerToken}")
    }
    if (xUserId != null && !xUserId.isBlank()) {
        conn.setRequestProperty('X-User-Id', xUserId)
    }
    if (body != null) {
        conn.setDoOutput(true)
        conn.setRequestProperty('Content-Type', 'application/json')
        def payload = body instanceof String ? body : JsonOutput.toJson(body)
        conn.outputStream.withWriter(StandardCharsets.UTF_8.name()) { it << payload }
    }
    int code = conn.responseCode
    def stream = (code >= 200 && code < 400) ? conn.inputStream : conn.errorStream
    String text = stream != null ? stream.getText(StandardCharsets.UTF_8.name()) : ''
    [code: code, text: text]
}

def observerQueueSize = {
    def adminToken = props.get('classroom.adminToken')
    def adminUserId = props.get('classroom.adminUserId')
    if (adminToken == null || adminToken.toString().isBlank()) {
        return -1L
    }
    def appMode = readCfg('observer_app_mode', 'workflow')
    def resp = request('GET', "/lab/admin/pool/queue-stats?appMode=${URLEncoder.encode(appMode, StandardCharsets.UTF_8.name())}", adminToken.toString(), adminUserId?.toString(), null)
    if (resp.code != 200 || resp.text == null || resp.text.isBlank()) {
        return -1L
    }
    def root = slurper.parseText(resp.text)
    def data = root?.data ?: root
    if (data instanceof List && !data.isEmpty()) {
        def queueSize = data[0]?.queueSize
        return queueSize == null ? -1L : queueSize as long
    }
    return -1L
}

def failSample = { int code, String message, String body = '', boolean countAsRunFailed = true ->
    if (countAsRunFailed) {
        incProp('classroom.streamFailed', 1L)
    }
    SampleResult.setSuccessful(false)
    SampleResult.setResponseCode(String.valueOf(code))
    SampleResult.setResponseMessage(message)
    SampleResult.setResponseData(body != null ? body : '', StandardCharsets.UTF_8.name())
}

def username = vars.get('username')
def password = vars.get('password')
def taskId = vars.get('task_id')
def mode = readCfg('mode', readCfg('default_mode', 'standard'))
def graphData = parseJsonText(vars.get('graph_data_json'), [:])
def inputs = parseJsonText(vars.get('inputs_json'), [:])
def query = vars.get('query')

props.put('classroom.targetConcurrency', String.valueOf(ctx.getThreadGroup().getNumThreads()))

try {
    def loginResp = request('POST', '/users/login', null, null, [username: username, password: password])
    if (loginResp.code != 200) {
        failSample(loginResp.code, "登录失败 code=${loginResp.code}", loginResp.text)
        return
    }

    def loginRoot = slurper.parseText(loginResp.text)
    def loginData = loginRoot?.data ?: loginRoot
    def token = loginData?.token?.toString()
    def userId = loginData?.userId?.toString()
    if (token == null || token.isBlank() || userId == null || userId.isBlank()) {
        failSample(500, '登录响应缺少 token 或 userId', loginResp.text)
        return
    }

    def saveResp = request('POST', "/lab/${mode}/workflow", token, userId, [userId: userId, taskId: taskId, graphData: graphData])
    if (saveResp.code != 200) {
        failSample(saveResp.code, "保存工作流失败 code=${saveResp.code}", saveResp.text)
        return
    }

    def preflightResp = request('GET', "/lab/${mode}/run/preflight?userId=${URLEncoder.encode(userId, StandardCharsets.UTF_8.name())}", token, userId, null)
    if (preflightResp.code != 200) {
        failSample(preflightResp.code, "预检失败 code=${preflightResp.code}", preflightResp.text)
        return
    }

    def preflightRoot = slurper.parseText(preflightResp.text)
    def preflightData = preflightRoot?.data ?: preflightRoot
    boolean running = Boolean.TRUE.equals(preflightData?.running)
    if (running) {
        incProp('classroom.preflightBlocked', 1L)
        SampleResult.setSuccessful(true)
        SampleResult.setResponseCode('200')
        SampleResult.setResponseMessage('Preflight blocked by running workflow')
        SampleResult.setResponseData(JsonOutput.toJson([result: 'preflight_blocked', userId: userId]), StandardCharsets.UTF_8.name())
        return
    }

    HttpURLConnection conn = (HttpURLConnection) new URL("${readCfg('protocol', 'http')}://${readCfg('host', 'localhost')}:${readCfg('port', '8080')}${readCfg('api_prefix', '/api')}/lab/${mode}/execute/stream").openConnection()
    conn.setRequestMethod('POST')
    conn.setConnectTimeout(15000)
    conn.setReadTimeout(0)
    conn.setDoOutput(true)
    conn.setRequestProperty('Content-Type', 'application/json')
    conn.setRequestProperty('Accept', 'text/event-stream')
    conn.setRequestProperty('Authorization', "Bearer ${token}")
    conn.setRequestProperty('X-User-Id', userId)

    def executeBody = [userId: userId, taskId: taskId, inputs: inputs]
    if (query != null && !query.trim().isEmpty()) {
        executeBody.query = query
    }

    def startNs = System.nanoTime()
    conn.outputStream.withWriter(StandardCharsets.UTF_8.name()) { it << JsonOutput.toJson(executeBody) }
    int code = conn.responseCode
    if (code != 200) {
        String errText = conn.errorStream != null ? conn.errorStream.getText(StandardCharsets.UTF_8.name()) : ''
        incProp('classroom.runtimeRejected', 1L)
        long queueSize = observerQueueSize()
        if (queueSize > 0) {
            incProp('classroom.queueObserved', 1L)
        }
        failSample(code, "运行请求被拒绝 code=${code}", errText, false)
        return
    }

    boolean firstPacketSeen = false
    boolean runFailed = false
    long firstPacketMs = -1L

    conn.inputStream.withReader(StandardCharsets.UTF_8.name()) { reader ->
        String line
        while ((line = reader.readLine()) != null) {
            if (!line.startsWith('data:')) {
                continue
            }
            String payload = line.substring(5).trim()
            if (payload.isEmpty()) {
                continue
            }
            if (!firstPacketSeen) {
                firstPacketSeen = true
                firstPacketMs = ((System.nanoTime() - startNs) / 1_000_000L)
                incProp('classroom.streamStarted', 1L)
                addProp('classroom.firstPacketSumMs', firstPacketMs)
                maxProp('classroom.firstPacketMaxMs', firstPacketMs)
                SampleResult.setLatency(firstPacketMs)
            }
            try {
                def eventRoot = slurper.parseText(payload)
                def eventName = eventRoot?.event?.toString()
                def eventData = eventRoot?.data
                if ('error'.equalsIgnoreCase(eventName)) {
                    runFailed = true
                }
                def status = eventData instanceof Map ? eventData.status?.toString() : null
                if (status != null && 'failed'.equalsIgnoreCase(status)) {
                    runFailed = true
                }
            } catch (Exception ignore) {
            }
        }
    }

    long completeMs = ((System.nanoTime() - startNs) / 1_000_000L)
    addProp('classroom.completeSumMs', completeMs)
    incProp('classroom.completeCount', 1L)
    maxProp('classroom.completeMaxMs', completeMs)

    if (firstPacketSeen && !runFailed) {
        incProp('classroom.streamCompleted', 1L)
    } else {
        incProp('classroom.streamFailed', 1L)
    }

    SampleResult.setSuccessful(!runFailed)
    SampleResult.setResponseCode('200')
    SampleResult.setResponseMessage(runFailed ? 'Stream finished with failure event' : 'Stream completed')
    SampleResult.setResponseData(JsonOutput.toJson([
            userId        : userId,
            taskId        : taskId,
            firstPacketMs : firstPacketMs,
            completeMs    : completeMs,
            runFailed     : runFailed
    ]), StandardCharsets.UTF_8.name())
} catch (SocketTimeoutException ex) {
    failSample(500, '前置链路超时（15s）', ex.toString())
    log.warn("6.5 课堂并发运行链路测试出现前置链路超时：${ex.message}")
} catch (Exception ex) {
    failSample(500, ex.getMessage(), ex.toString())
    log.error('6.5 课堂并发运行链路测试执行失败', ex)
}
