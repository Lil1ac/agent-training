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

long concurrency = asLong('classroom.targetConcurrency')
long poolCapacity = asLong('classroom.poolCapacity')
long firstBatchAllocated = asLong('classroom.firstBatchAllocated')
long firstBatchBusy = asLong('classroom.firstBatchBusy')
long retryAllocated = asLong('classroom.retryAllocated')
long completed = asLong('classroom.streamCompleted')
long failed = asLong('classroom.streamFailed')
long preflightBlocked = asLong('classroom.preflightBlocked')
long runtimeRejected = asLong('classroom.runtimeRejected')
long maxBusySlots = asLong('classroom.maxBusySlots')
long duplicateAssignments = asLong('classroom.concurrentDuplicateAssignments')
long finalIdleCount = asLong('classroom.finalIdleCount')
long finalBusyCount = asLong('classroom.finalBusyCount')
long firstPacketSumMs = asLong('classroom.firstPacketSumMs')
long completeSumMs = asLong('classroom.completeSumMs')
long completeCount = asLong('classroom.completeCount')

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
                "/lab/admin/pool/stats?appMode=${URLEncoder.encode(appMode, StandardCharsets.UTF_8.name())}&includeSlots=true",
                adminToken,
                adminUserId)
        if (resp.code == 200 && resp.text != null && !resp.text.isBlank()) {
            def root = new JsonSlurper().parseText(resp.text)
            def data = root?.data ?: root
            if (data instanceof List && !data.isEmpty()) {
                def stat = data[0]
                finalBusyCount = (stat?.busyCount ?: 0) as long
                finalIdleCount = (stat?.idleCount ?: 0) as long
                poolCapacity = finalBusyCount + finalIdleCount
                slotReleaseOk = finalBusyCount == 0
                slotReleaseRemark = "idleCount=${finalIdleCount};busyCount=${finalBusyCount}"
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

def usedAppIdsRaw = props.get('classroom.usedAppIds')?.toString()
Set<String> usedAppIds = new LinkedHashSet<>()
if (usedAppIdsRaw != null && !usedAppIdsRaw.isBlank()) {
    usedAppIdsRaw.split(/\|/).findAll { !it.isBlank() }.each { usedAppIds.add(it) }
}
long actualUsedAppCount = usedAppIds.size()
long reuseCount = completed > actualUsedAppCount ? completed - actualUsedAppCount : 0L
BigDecimal avgFirstPacketSec = completed > 0 ? (firstPacketSumMs / completed) / 1000G : 0G
BigDecimal avgCompleteSec = completeCount > 0 ? (completeSumMs / completeCount) / 1000G : 0G

def summaryPath = readCfg('summary_output', 'D:/prog/agent-training/scripts/jmeter/app-pool-limited-summary.csv')
def output = Paths.get(summaryPath)
Files.createDirectories(output.parent)

def header = 'pool_capacity,concurrency,first_batch_allocated,first_batch_busy_or_queued,retry_allocated,final_completed,run_failed,preflight_or_lock_blocked,runtime_rejected,actual_used_app_count,max_busy_slots,reuse_count,concurrent_duplicate_assignments,final_idle_count,final_busy_count,slot_release_ok,avg_first_packet_s,avg_complete_s,used_app_ids,slot_release_remark\n'
def row = [
        poolCapacity,
        concurrency,
        firstBatchAllocated,
        firstBatchBusy,
        retryAllocated,
        completed,
        failed,
        preflightBlocked,
        runtimeRejected,
        actualUsedAppCount,
        maxBusySlots,
        reuseCount,
        duplicateAssignments,
        finalIdleCount,
        finalBusyCount,
        slotReleaseOk,
        avgFirstPacketSec.setScale(3, BigDecimal.ROUND_HALF_UP),
        avgCompleteSec.setScale(3, BigDecimal.ROUND_HALF_UP),
        "\"${usedAppIds.join('|')}\"",
        "\"${slotReleaseRemark}\""
].join(',') + '\n'

if (!Files.exists(output)) {
    Files.write(output, header.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE)
}
Files.write(output, row.getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND)
props.put('classroom.summaryWritten', 'true')

def body = JsonOutput.toJson([
        poolCapacity                    : poolCapacity,
        concurrency                     : concurrency,
        firstBatchAllocated             : firstBatchAllocated,
        firstBatchBusyOrQueued          : firstBatchBusy,
        retryAllocated                  : retryAllocated,
        finalCompleted                  : completed,
        runFailed                       : failed,
        actualUsedAppCount              : actualUsedAppCount,
        maxBusySlots                    : maxBusySlots,
        reuseCount                      : reuseCount,
        concurrentDuplicateAssignments  : duplicateAssignments,
        finalIdleCount                  : finalIdleCount,
        finalBusyCount                  : finalBusyCount,
        slotReleaseOk                   : slotReleaseOk,
        avgFirstPacketSeconds           : avgFirstPacketSec,
        avgCompleteSeconds              : avgCompleteSec,
        usedAppIds                      : usedAppIds,
        summaryOutput                   : summaryPath,
        slotReleaseRemark               : slotReleaseRemark
])

SampleResult.setSuccessful(true)
SampleResult.setResponseCodeOK()
SampleResult.setResponseMessage('App Pool limited summary written')
SampleResult.setResponseData(body, StandardCharsets.UTF_8.name())
