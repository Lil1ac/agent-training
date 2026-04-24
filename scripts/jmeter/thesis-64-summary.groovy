import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.text.SimpleDateFormat

def tracked = [
    task_list     : 'GET /api/task/list',
    workflow_view : 'GET /api/lab/standard/view',
    step_validate : 'POST /api/lab/standard/step/validate',
    run_preflight : 'GET /api/lab/standard/run/preflight',
    execution_trace_list : 'GET /api/execution-trace/list',
    task_stats    : 'GET /api/execution-trace/stats'
]

def outputPath = vars.get('thesis64_summary_file')
if (!outputPath) {
    outputPath = 'D:/prog/agent-training/scripts/jmeter/thesis-64-summary.csv'
}

def path = Paths.get(outputPath)
def parent = path.getParent()
if (parent != null) {
    Files.createDirectories(parent)
}

def gb2312 = Charset.forName('GB2312')
def runTs = props.get('thesis64.current_run_time')
def tsMillis = runTs ? (runTs as long) : System.currentTimeMillis()
def timestamp = new SimpleDateFormat('yyyy-MM-dd HH:mm:ss').format(new Date(tsMillis))

def fmt2 = { double v -> String.format(Locale.US, '%.2f', v) }
def p95 = { List<Long> values ->
    if (!values || values.isEmpty()) {
        return 0L
    }
    Collections.sort(values)
    int idx = (int) Math.ceil(values.size() * 0.95d) - 1
    idx = Math.max(0, Math.min(idx, values.size() - 1))
    return values.get(idx)
}

def lines = []
tracked.each { apiCode, label ->
    def base = "thesis64.${apiCode}."
    long count = (props.get(base + 'count') ?: '0') as long
    if (count <= 0L) {
        return
    }
    long error = (props.get(base + 'error') ?: '0') as long
    long sum = (props.get(base + 'sum') ?: '0') as long
    long min = (props.get(base + 'min') ?: '0') as long
    long max = (props.get(base + 'max') ?: '0') as long
    long start = (props.get(base + 'start') ?: '0') as long
    long end = (props.get(base + 'end') ?: '0') as long
    int threads = (props.get(base + 'threads') ?: '0') as int
    def timesStr = props.get(base + 'times') ?: ''
    List<Long> values = timesStr ? timesStr.split(',').collect { it as long } : []

    double avg = count > 0 ? (sum * 1.0d / count) : 0.0d
    double errRate = count > 0 ? (error * 100.0d / count) : 0.0d
    long window = Math.max(1L, end - start)
    double throughput = count * 1000.0d / window

    lines << [
        timestamp,
        apiCode,
        label,
        threads,
        count,
        error,
        fmt2(errRate),
        Math.round(avg),
        p95(values),
        min,
        max,
        fmt2(throughput)
    ].join(',')
}

if (!lines.isEmpty()) {
    def fileExists = Files.exists(path)
    def needHeader = !fileExists || Files.size(path) == 0L
    if (needHeader) {
        def header = 'run_time,api_code,api_label,concurrency,sample_count,error_count,error_rate_pct,avg_ms,p95_ms,min_ms,max_ms,throughput_req_s' + System.lineSeparator()
        Files.write(path, header.getBytes(gb2312), StandardOpenOption.CREATE, StandardOpenOption.APPEND)
    }
    def body = lines.join(System.lineSeparator()) + System.lineSeparator()
    Files.write(path, body.getBytes(gb2312), StandardOpenOption.CREATE, StandardOpenOption.APPEND)
    log.info("6.4 summary appended to {}", outputPath)
}

tracked.keySet().each { apiCode ->
    def base = "thesis64.${apiCode}."
    props.remove(base + 'count')
    props.remove(base + 'error')
    props.remove(base + 'sum')
    props.remove(base + 'min')
    props.remove(base + 'max')
    props.remove(base + 'start')
    props.remove(base + 'end')
    props.remove(base + 'times')
    props.remove(base + 'threads')
}
props.remove('thesis64.initialized')
props.remove('thesis64.current_run')
props.remove('thesis64.current_run_time')
