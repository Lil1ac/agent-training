import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardOpenOption

if ('true'.equalsIgnoreCase(props.get('classroom.summaryWritten'))) {
    SampleResult.setSuccessful(true)
    SampleResult.setResponseCodeOK()
    SampleResult.setResponseMessage('Summary already written')
    return
}

def readCfg = { String key, String defaultValue = '' ->
    def value = vars.get(key)
    if (value == null || value.toString().trim().isEmpty()) {
        return defaultValue
    }
    return value.toString()
}

def asLong = { String key ->
    def value = props.get(key)
    if (value == null || value.toString().trim().isEmpty()) {
        return 0L
    }
    return value.toString() as long
}

def request = { String method, String path, String bearerToken = null, String xUserId = null ->
    def protocol = readCfg('protocol', 'http')
    def host = readCfg('host', 'localhost')
    def port = readCfg('port', '8080')
    def apiPrefix = readCfg('api_prefix', '/api')
    HttpURLConnection conn = (HttpURLConnection) new URL("${protocol}://${host}:${port}${apiPrefix}${path}").openConnection()
    conn.setRequestMethod(method)
    conn.setConnectTimeout(10000)
    conn.setReadTimeout(10000)
    conn.setRequestProperty('Accept', 'application/json')
    if (bearerToken != null && !bearerToken.isBlank()) {
        conn.setRequestProperty('Authorization', "Bearer ${bearerToken}")
    }
    if (xUserId != null && !xUserId.isBlank()) {
        conn.setRequestProperty('X-User-Id', xUserId)
    }
    int code = conn.responseCode
    String text = (code >= 200 && code < 400 ? conn.inputStream : conn.errorStream)?.getText(StandardCharsets.UTF_8.name()) ?: ''
    [code: code, text: text]
}

long started = asLong('classroom.streamStarted')
long completed = asLong('classroom.streamCompleted')
long failed = asLong('classroom.streamFailed')
long preflightBlocked = asLong('classroom.preflightBlocked')
long runtimeRejected = asLong('classroom.runtimeRejected')
long queueObserved = asLong('classroom.queueObserved')
long firstPacketSumMs = asLong('classroom.firstPacketSumMs')
long completeSumMs = asLong('classroom.completeSumMs')
long completeCount = asLong('classroom.completeCount')
long concurrency = asLong('classroom.targetConcurrency')

BigDecimal avgFirstPacketSec = started > 0 ? (firstPacketSumMs / started) / 1000G : 0G
BigDecimal avgCompleteSec = completeCount > 0 ? (completeSumMs / completeCount) / 1000G : 0G

boolean slotReleaseOk = false
String slotReleaseRemark = 'unknown'
try {
    def adminToken = props.get('classroom.adminToken')?.toString()
    def adminUserId = props.get('classroom.adminUserId')?.toString()
    if (adminToken == null || adminToken.isBlank()) {
        slotReleaseRemark = 'observer_not_configured'
    } else {
        def appMode = readCfg('observer_app_mode', 'workflow')
        def resp = request('GET',
                "/lab/pool/stats?appMode=${URLEncoder.encode(appMode, StandardCharsets.UTF_8.name())}&includeSlots=true",
                adminToken,
                adminUserId)
        if (resp.code == 200 && resp.text != null && !resp.text.isBlank()) {
            def root = new JsonSlurper().parseText(resp.text)
            def data = root?.data ?: root
            if (data instanceof List && !data.isEmpty()) {
                def busyCount = (data[0]?.busyCount ?: 0) as int
                slotReleaseOk = busyCount == 0
                slotReleaseRemark = "busyCount=${busyCount}"
            } else {
                slotReleaseRemark = 'pool_stats_empty'
            }
        } else {
            slotReleaseRemark = "pool_stats_http_${resp.code}"
        }
    }
} catch (Exception ex) {
    slotReleaseRemark = ex.message
}

props.put('classroom.slotReleaseOk', slotReleaseOk ? 'true' : 'false')

def summaryPath = readCfg('summary_output', 'D:/prog/agent-training/scripts/jmeter/classroom-run-chain-summary.csv')
def output = Paths.get(summaryPath)
Files.createDirectories(output.parent)

def header = 'concurrency,stream_started,stream_completed,preflight_or_lock_blocked,queue_observed_count,runtime_rejected_count,run_failed_count,avg_first_packet_s,avg_complete_s,slot_release_ok,slot_release_remark\n'
def row = [
        concurrency,
        started,
        completed,
        preflightBlocked,
        queueObserved,
        runtimeRejected,
        failed,
        avgFirstPacketSec.setScale(3, BigDecimal.ROUND_HALF_UP),
        avgCompleteSec.setScale(3, BigDecimal.ROUND_HALF_UP),
        slotReleaseOk,
        "\"${slotReleaseRemark}\""
].join(',') + '\n'

if (!Files.exists(output)) {
    Files.write(output, header.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE)
}
Files.write(output, row.getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND)
props.put('classroom.summaryWritten', 'true')

def body = JsonOutput.toJson([
        concurrency               : concurrency,
        streamStarted             : started,
        streamCompleted           : completed,
        preflightOrLockBlocked    : preflightBlocked,
        queueObservedCount        : queueObserved,
        runtimeRejectedCount      : runtimeRejected,
        runFailedCount            : failed,
        avgFirstPacketSeconds     : avgFirstPacketSec,
        avgCompleteSeconds        : avgCompleteSec,
        slotReleaseOk             : slotReleaseOk,
        slotReleaseRemark         : slotReleaseRemark,
        summaryOutput             : summaryPath
])

SampleResult.setSuccessful(true)
SampleResult.setResponseCodeOK()
SampleResult.setResponseMessage('Classroom summary written')
SampleResult.setResponseData(body, StandardCharsets.UTF_8.name())
