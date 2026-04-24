/*
 * 6.4 高频接口指标采集监听器
 * 仅聚合目标业务接口，忽略登录/刷新等辅助请求。
 */

def tracked = [
    'GET /api/task/list'                    : 'task_list',
    'GET /api/lab/standard/view'            : 'workflow_view',
    'POST /api/lab/standard/step/validate'  : 'step_validate',
    'GET /api/lab/standard/run/preflight'   : 'run_preflight',
    'GET /api/execution-trace/list'         : 'execution_trace_list',
    'GET /api/execution-trace/stats'        : 'task_stats'
]

def sample = prev
if (sample == null) {
    return
}

def label = sample.getSampleLabel()
def apiCode = tracked[label]
if (apiCode == null) {
    return
}

def resetAll = {
    tracked.values().each { code ->
        def prefix = "thesis64.${code}."
        props.remove(prefix + 'count')
        props.remove(prefix + 'error')
        props.remove(prefix + 'sum')
        props.remove(prefix + 'min')
        props.remove(prefix + 'max')
        props.remove(prefix + 'start')
        props.remove(prefix + 'end')
        props.remove(prefix + 'times')
        props.remove(prefix + 'threads')
    }
}

def runStamp = props.get('START.MS') ?: ''
def base = "thesis64.${apiCode}."
synchronized (props) {
    if ((props.get('thesis64.current_run') ?: '') != runStamp) {
        resetAll()
        props.put('thesis64.current_run', runStamp)
        props.put('thesis64.current_run_time', String.valueOf(System.currentTimeMillis()))
        props.put('thesis64.initialized', 'true')
    } else if (!props.get('thesis64.initialized')) {
        resetAll()
        props.put('thesis64.initialized', 'true')
    }

    long count = (props.get(base + 'count') ?: '0') as long
    long error = (props.get(base + 'error') ?: '0') as long
    long sum = (props.get(base + 'sum') ?: '0') as long
    long min = (props.get(base + 'min') ?: String.valueOf(Long.MAX_VALUE)) as long
    long max = (props.get(base + 'max') ?: '0') as long
    long start = (props.get(base + 'start') ?: String.valueOf(Long.MAX_VALUE)) as long
    long end = (props.get(base + 'end') ?: '0') as long
    int threads = (props.get(base + 'threads') ?: '0') as int

    long elapsed = sample.getTime()
    count += 1L
    if (!sample.isSuccessful()) {
        error += 1L
    }
    sum += elapsed
    min = Math.min(min, elapsed)
    max = Math.max(max, elapsed)
    start = Math.min(start, sample.getStartTime())
    end = Math.max(end, sample.getEndTime())
    threads = Math.max(threads, sample.getAllThreads())

    def timesKey = base + 'times'
    def currentTimes = props.get(timesKey)
    def nextTimes = currentTimes ? (currentTimes + ',' + elapsed) : String.valueOf(elapsed)

    props.put(base + 'count', String.valueOf(count))
    props.put(base + 'error', String.valueOf(error))
    props.put(base + 'sum', String.valueOf(sum))
    props.put(base + 'min', String.valueOf(min))
    props.put(base + 'max', String.valueOf(max))
    props.put(base + 'start', String.valueOf(start))
    props.put(base + 'end', String.valueOf(end))
    props.put(base + 'threads', String.valueOf(threads))
    props.put(timesKey, nextTimes)
}
