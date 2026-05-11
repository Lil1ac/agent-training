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

def rememberAppIds = { Collection ids ->
    if (ids == null || ids.isEmpty()) {
        return
    }
    synchronized (props) {
        Set<String> merged = new LinkedHashSet<>()
        def current = props.get('classroom.usedAppIds')?.toString()
        if (current != null && !current.isBlank()) {
            current.split(/\|/).findAll { !it.isBlank() }.each { merged.add(it) }
        }
        ids.findAll { it != null && !it.toString().isBlank() }.each { merged.add(it.toString()) }
        props.put('classroom.usedAppIds', merged.join('|'))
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

def observePoolStats = {
    def adminToken = props.get('classroom.adminToken')?.toString()
    def adminUserId = props.get('classroom.adminUserId')?.toString()
    if (adminToken == null || adminToken.isBlank()) {
        return
    }
    try {
        def appMode = readCfg('observer_app_mode', 'workflow')
        def resp = request('GET',
                "/lab/admin/pool/stats?appMode=${URLEncoder.encode(appMode, StandardCharsets.UTF_8.name())}&includeSlots=true",
                adminToken,
                adminUserId)
        if (resp.code != 200 || resp.text == null || resp.text.isBlank()) {
            return
        }
        def root = slurper.parseText(resp.text)
        def data = root?.data ?: root
        if (!(data instanceof List) || data.isEmpty()) {
            return
        }
        def stat = data[0]
        long busy = (stat?.busyCount ?: 0) as long
        long idle = (stat?.idleCount ?: 0) as long
        maxProp('classroom.maxBusySlots', busy)
        props.put('classroom.finalBusyCount', Long.toString(busy))
        props.put('classroom.finalIdleCount', Long.toString(idle))
        props.put('classroom.poolCapacity', Long.toString(idle + busy))

        def busySlots = (stat?.slots ?: []).findAll { String.valueOf(it?.status).equalsIgnoreCase('busy') }
        rememberAppIds(busySlots.collect { it?.appId })
        def duplicateBusy = busySlots.groupBy { it?.appId }.findAll { k, v -> k != null && v.size() > 1 }.size()
        if (duplicateBusy > 0) {
            incProp('classroom.concurrentDuplicateAssignments', duplicateBusy as long)
        }
    } catch (Exception ex) {
        log.warn("App Pool状态采样失败：${ex.message}")
    }
}

def isPoolBusyCode = { Object code ->
    def raw = code == null ? '' : code.toString()
    raw in ['app_pool_queued', 'workflow_pool_exhausted', 'app_pool_unavailable']
}

def executeOnce = { String token, String userId, String taskId, Object inputs, String query, int attemptNo ->
    HttpURLConnection conn = (HttpURLConnection) new URL("${readCfg('protocol', 'http')}://${readCfg('host', 'localhost')}:${readCfg('port', '8080')}${readCfg('api_prefix', '/api')}/lab/${readCfg('mode', readCfg('default_mode', 'standard'))}/execute/stream").openConnection()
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

    observePoolStats()
    def startNs = System.nanoTime()
    conn.outputStream.withWriter(StandardCharsets.UTF_8.name()) { it << JsonOutput.toJson(executeBody) }
    int code = conn.responseCode
    if (code != 200) {
        String errText = conn.errorStream != null ? conn.errorStream.getText(StandardCharsets.UTF_8.name()) : ''
        boolean busy = errText.contains('app_pool_queued') || errText.contains('workflow_pool_exhausted') || errText.contains('app_pool_unavailable')
        return [state: busy ? 'busy' : 'rejected', code: code, body: errText, firstPacketMs: -1L, completeMs: 0L]
    }

    boolean firstPacketSeen = false
    boolean runFailed = false
    boolean poolBusy = false
    long firstPacketMs = -1L
    String errorCode = ''
    String errorMessage = ''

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
                SampleResult.setLatency(firstPacketMs)
                observePoolStats()
            }
            try {
                def eventRoot = slurper.parseText(payload)
                def eventName = eventRoot?.event?.toString()
                def eventData = eventRoot?.data
                def codeValue = eventRoot?.code ?: (eventData instanceof Map ? eventData?.code : null)
                if (isPoolBusyCode(codeValue)) {
                    poolBusy = true
                    errorCode = codeValue.toString()
                    errorMessage = eventRoot?.message?.toString() ?: ''
                } else if ('error'.equalsIgnoreCase(eventName)) {
                    runFailed = true
                    errorCode = codeValue?.toString() ?: 'stream_error'
                    errorMessage = eventRoot?.message?.toString() ?: ''
                }
                def status = eventData instanceof Map ? eventData.status?.toString() : null
                if (status != null && 'failed'.equalsIgnoreCase(status)) {
                    runFailed = true
                }
            } catch (Exception ignore) {
                if (payload.contains('app_pool_queued') || payload.contains('workflow_pool_exhausted') || payload.contains('app_pool_unavailable')) {
                    poolBusy = true
                }
            }
        }
    }

    long completeMs = ((System.nanoTime() - startNs) / 1_000_000L)
    observePoolStats()
    if (poolBusy) {
        return [state: 'busy', code: 200, body: errorMessage, firstPacketMs: firstPacketMs, completeMs: completeMs, errorCode: errorCode]
    }
    if (firstPacketSeen && !runFailed) {
        return [state: 'completed', code: 200, body: '', firstPacketMs: firstPacketMs, completeMs: completeMs]
    }
    return [state: 'failed', code: 200, body: errorMessage, firstPacketMs: firstPacketMs, completeMs: completeMs, errorCode: errorCode]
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
int retryMax = (readCfg('app_pool_retry_max', '12') as int)
long retryIntervalMs = (readCfg('app_pool_retry_interval_ms', '3000') as long)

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
    if (Boolean.TRUE.equals(preflightData?.running)) {
        incProp('classroom.preflightBlocked', 1L)
        SampleResult.setSuccessful(true)
        SampleResult.setResponseCode('200')
        SampleResult.setResponseMessage('Preflight blocked by running workflow')
        SampleResult.setResponseData(JsonOutput.toJson([result: 'preflight_blocked', userId: userId]), StandardCharsets.UTF_8.name())
        return
    }

    Map finalAttempt = null
    int attemptNo = 1
    while (attemptNo <= retryMax + 1) {
        def result = executeOnce(token, userId, taskId, inputs, query, attemptNo)
        finalAttempt = result
        if (result.state == 'completed') {
            if (attemptNo == 1) {
                incProp('classroom.firstBatchAllocated', 1L)
            } else {
                incProp('classroom.retryAllocated', 1L)
            }
            incProp('classroom.streamStarted', 1L)
            incProp('classroom.streamCompleted', 1L)
            addProp('classroom.firstPacketSumMs', result.firstPacketMs as long)
            addProp('classroom.completeSumMs', result.completeMs as long)
            incProp('classroom.completeCount', 1L)
            maxProp('classroom.firstPacketMaxMs', result.firstPacketMs as long)
            maxProp('classroom.completeMaxMs', result.completeMs as long)
            break
        }
        if (result.state == 'busy') {
            if (attemptNo == 1) {
                incProp('classroom.firstBatchBusy', 1L)
            }
            incProp('classroom.queueObserved', 1L)
            if (attemptNo <= retryMax) {
                Thread.sleep(retryIntervalMs)
                attemptNo++
                continue
            }
        } else if (result.state == 'rejected') {
            incProp('classroom.runtimeRejected', 1L)
        }
        incProp('classroom.streamFailed', 1L)
        break
    }

    boolean ok = finalAttempt?.state == 'completed'
    SampleResult.setSuccessful(ok)
    SampleResult.setResponseCode(finalAttempt?.code?.toString() ?: '500')
    SampleResult.setResponseMessage(ok ? 'Stream completed after app pool allocation' : "Run ended as ${finalAttempt?.state}")
    SampleResult.setResponseData(JsonOutput.toJson([
            userId       : userId,
            taskId       : taskId,
            attempts     : attemptNo,
            finalState   : finalAttempt?.state,
            firstPacketMs: finalAttempt?.firstPacketMs,
            completeMs   : finalAttempt?.completeMs,
            errorCode    : finalAttempt?.errorCode,
            body         : finalAttempt?.body
    ]), StandardCharsets.UTF_8.name())
} catch (SocketTimeoutException ex) {
    failSample(500, '前置链路超时（15s）', ex.toString())
    log.warn("6.4.3 App Pool资源受限测试出现前置链路超时：${ex.message}")
} catch (Exception ex) {
    failSample(500, ex.getMessage(), ex.toString())
    log.error('6.4.3 App Pool资源受限测试执行失败', ex)
}
