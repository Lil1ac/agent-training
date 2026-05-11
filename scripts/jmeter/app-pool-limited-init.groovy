import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

def readVar = { String key, String defaultValue = '' ->
    def value = vars.get(key)
    if (value == null || value.toString().trim().isEmpty()) {
        return defaultValue
    }
    return value.toString()
}

def resetKeys = [
        'classroom.preflightBlocked',
        'classroom.streamStarted',
        'classroom.streamCompleted',
        'classroom.streamFailed',
        'classroom.runtimeRejected',
        'classroom.queueObserved',
        'classroom.firstBatchAllocated',
        'classroom.firstBatchBusy',
        'classroom.retryAllocated',
        'classroom.maxBusySlots',
        'classroom.usedAppIds',
        'classroom.concurrentDuplicateAssignments',
        'classroom.finalIdleCount',
        'classroom.finalBusyCount',
        'classroom.poolCapacity',
        'classroom.firstPacketSumMs',
        'classroom.completeSumMs',
        'classroom.completeCount',
        'classroom.firstPacketMaxMs',
        'classroom.completeMaxMs',
        'classroom.slotReleaseOk',
        'classroom.targetConcurrency',
        'classroom.adminToken',
        'classroom.adminUserId',
        'classroom.summaryWritten'
]
resetKeys.each { props.remove(it) }
props.put('classroom.preflightBlocked', '0')
props.put('classroom.streamStarted', '0')
props.put('classroom.streamCompleted', '0')
props.put('classroom.streamFailed', '0')
props.put('classroom.runtimeRejected', '0')
props.put('classroom.queueObserved', '0')
props.put('classroom.firstBatchAllocated', '0')
props.put('classroom.firstBatchBusy', '0')
props.put('classroom.retryAllocated', '0')
props.put('classroom.maxBusySlots', '0')
props.put('classroom.usedAppIds', '')
props.put('classroom.concurrentDuplicateAssignments', '0')
props.put('classroom.finalIdleCount', '0')
props.put('classroom.finalBusyCount', '0')
props.put('classroom.poolCapacity', '10')
props.put('classroom.firstPacketSumMs', '0')
props.put('classroom.completeSumMs', '0')
props.put('classroom.completeCount', '0')
props.put('classroom.firstPacketMaxMs', '0')
props.put('classroom.completeMaxMs', '0')
props.put('classroom.slotReleaseOk', 'UNKNOWN')
props.put('classroom.summaryWritten', 'false')

def observerUsername = readVar('observer_username')
def observerPassword = readVar('observer_password')
def protocol = readVar('protocol', 'http')
def host = readVar('host', 'localhost')
def port = readVar('port', '8080')
def apiPrefix = readVar('api_prefix', '/api')

if (!observerUsername.isEmpty() && !observerPassword.isEmpty()) {
    def loginUrl = new URL("${protocol}://${host}:${port}${apiPrefix}/users/login")
    HttpURLConnection conn = (HttpURLConnection) loginUrl.openConnection()
    conn.setRequestMethod('POST')
    conn.setConnectTimeout(10000)
    conn.setReadTimeout(10000)
    conn.setDoOutput(true)
    conn.setRequestProperty('Content-Type', 'application/json')
    conn.setRequestProperty('Accept', 'application/json')

    def payload = JsonOutput.toJson([username: observerUsername, password: observerPassword])
    conn.outputStream.withWriter(StandardCharsets.UTF_8.name()) { it << payload }

    int code = conn.responseCode
    def text = (code >= 200 && code < 400 ? conn.inputStream : conn.errorStream)?.getText(StandardCharsets.UTF_8.name()) ?: ''
    if (code == 200) {
        def root = new JsonSlurper().parseText(text)
        def data = root?.data ?: root
        if (data?.token && data?.userId) {
            props.put('classroom.adminToken', data.token.toString())
            props.put('classroom.adminUserId', data.userId.toString())
            log.info("6.4.3 App Pool资源受限测试观察者登录成功 userId=${data.userId}")
        } else {
            log.warn('6.4.3 App Pool资源受限测试观察者登录响应中未找到 token/userId')
        }
    } else {
        log.warn("6.4.3 App Pool资源受限测试观察者登录失败 code=${code} body=${text}")
    }
}

SampleResult.setSuccessful(true)
SampleResult.setResponseCodeOK()
SampleResult.setResponseMessage('App Pool limited counters initialized')
SampleResult.setResponseData('initialized', StandardCharsets.UTF_8.name())
