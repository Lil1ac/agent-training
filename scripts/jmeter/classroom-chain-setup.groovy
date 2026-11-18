import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

def readCfg = { String key, String defaultValue = '' ->
    def value = vars.get(key)
    if (value == null || value.toString().trim().isEmpty()) {
        return defaultValue
    }
    return value.toString()
}

def post = { String path, Map body, String bearerToken = null ->
    def protocol = readCfg('protocol', 'http')
    def host = readCfg('host', 'localhost')
    def port = readCfg('port', '8080')
    def apiPrefix = readCfg('api_prefix', '/agent/api')
    HttpURLConnection conn = (HttpURLConnection) new URL("${protocol}://${host}:${port}${apiPrefix}${path}").openConnection()
    conn.setRequestMethod('POST')
    conn.setConnectTimeout(15000)
    conn.setReadTimeout(60000)
    conn.setRequestProperty('Accept', 'application/json')
    if (bearerToken) {
        conn.setRequestProperty('Authorization', "Bearer ${bearerToken}")
    }
    try {
        conn.setDoOutput(true)
        conn.setRequestProperty('Content-Type', 'application/json')
        conn.outputStream.withWriter(StandardCharsets.UTF_8.name()) { it << JsonOutput.toJson(body) }
        int status = conn.responseCode
        def stream = status == 200 ? conn.inputStream : conn.errorStream
        String text = stream?.withCloseable { it.getText(StandardCharsets.UTF_8.name()) } ?: ''
        def payload = text ? new JsonSlurper().parseText(text) : null
        if (status != 200 || payload?.code != 200) {
            throw new IllegalStateException("${path} HTTP ${status}, code=${payload?.error?.code ?: payload?.code}")
        }
        payload.data
    } finally {
        conn.disconnect()
    }
}

def slurper = new JsonSlurper()

// 每个 CSV 行对应一名学生。登录和保存都在同时发起运行之前完成。
def threadNum = ctx.getThreadNum()
def username = vars.get('username')
def password = vars.get('password')
def taskId = vars.get('task_id')
def mode = readCfg('mode', 'experiment')
def graphDataRaw = vars.get('graph_data_json')
try {
    def graphData = graphDataRaw?.trim() ? slurper.parseText(graphDataRaw) : [:]
    def inputs = slurper.parseText(vars.get('inputs_json') ?: '{}')
    def login = post('/users/login', [username: username, password: password])
    if (!login?.token || !login?.userId || login.role != 'student') {
        throw new IllegalStateException('登录响应缺少学生身份或令牌')
    }
    post("/lab/${mode}/workflow", [userId: login.userId, taskId: taskId, graphData: graphData], login.token as String)
    props.get('classroom.students').put(threadNum, [token: login.token, userId: login.userId,
            taskId: taskId, mode: mode, inputs: inputs, query: vars.get('query')])
    SampleResult.setSuccessful(true)
    SampleResult.setResponseCodeOK()
} catch (Exception ex) {
    SampleResult.setSuccessful(false)
    SampleResult.setResponseCode('500')
    SampleResult.setResponseMessage("学生准备失败，线程 ${threadNum}")
    log.warn('学生准备失败，线程 {}，原因 {}', threadNum,
            ex instanceof IllegalStateException ? ex.message : ex.class.simpleName)
}
