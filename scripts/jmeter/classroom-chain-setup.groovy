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

def request = { String method, String path, String bearerToken = null, String xUserId = null, Object body = null ->
    def protocol = readCfg('protocol', 'http')
    def host = readCfg('host', 'localhost')
    def port = readCfg('port', '8080')
    def apiPrefix = readCfg('api_prefix', '/api')
    HttpURLConnection conn = (HttpURLConnection) new URL("${protocol}://${host}:${port}${apiPrefix}${path}").openConnection()
    conn.setRequestMethod(method)
    conn.setConnectTimeout(60000)
    conn.setReadTimeout(60000)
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

def slurper = new JsonSlurper()

// Use thread number as index — deterministic across Setup and Execute phases
def threadNum = ctx.getThreadNum()
def username = vars.get('username')
def password = vars.get('password')
def taskId = vars.get('task_id')
def mode = readCfg('mode', 'experiment')
def graphDataRaw = vars.get('graph_data_json')
def graphData = (graphDataRaw != null && !graphDataRaw.trim().isEmpty()) ? slurper.parseText(graphDataRaw) : [:]
def inputsRaw = vars.get('inputs_json') ?: '{}'
def query = vars.get('query') ?: ''

try {
    // Login
    def loginResp = request('POST', '/users/login', null, null, [username: username, password: password])
    if (loginResp.code != 200) {
        SampleResult.setSuccessful(false)
        SampleResult.setResponseCode(String.valueOf(loginResp.code))
        SampleResult.setResponseMessage("SetUp 登录失败: ${username}")
        SampleResult.setResponseData(loginResp.text, StandardCharsets.UTF_8.name())
        return
    }

    def loginRoot = slurper.parseText(loginResp.text)
    def loginData = loginRoot?.data ?: loginRoot
    def token = loginData?.token?.toString()
    def userId = loginData?.userId?.toString()
    if (token == null || token.isBlank() || userId == null || userId.isBlank()) {
        SampleResult.setSuccessful(false)
        SampleResult.setResponseCode('500')
        SampleResult.setResponseMessage("SetUp 登录响应缺字段: ${username}")
        SampleResult.setResponseData(loginResp.text, StandardCharsets.UTF_8.name())
        return
    }

    // Save workflow
    def saveResp = request('POST', "/lab/${mode}/workflow", token, userId,
            [userId: userId, taskId: taskId, graphData: graphData])
    if (saveResp.code != 200) {
        SampleResult.setSuccessful(false)
        SampleResult.setResponseCode(String.valueOf(saveResp.code))
        SampleResult.setResponseMessage("SetUp 保存工作流失败: ${username}")
        SampleResult.setResponseData(saveResp.text, StandardCharsets.UTF_8.name())
        return
    }

    // Store by thread number — deterministic across Setup and Execute
    props.put("classroom.token.${threadNum}", token)
    props.put("classroom.userId.${threadNum}", userId)
    props.put("classroom.taskId.${threadNum}", taskId)
    props.put("classroom.mode.${threadNum}", mode)
    props.put("classroom.graphData.${threadNum}", graphDataRaw ?: '{}')
    props.put("classroom.inputs.${threadNum}", inputsRaw)
    props.put("classroom.query.${threadNum}", query)
    props.put("classroom.username.${threadNum}", username)

    SampleResult.setSuccessful(true)
    SampleResult.setResponseCode('200')
    SampleResult.setResponseMessage("SetUp OK: ${username} (thread=${threadNum})")
    SampleResult.setResponseData(JsonOutput.toJson([threadNum: threadNum, username: username, userId: userId]), StandardCharsets.UTF_8.name())
} catch (Exception ex) {
    SampleResult.setSuccessful(false)
    SampleResult.setResponseCode('500')
    SampleResult.setResponseMessage("SetUp 异常: ${username} - ${ex.message}")
    log.error("SetUp 失败 [${username}]: ${ex.message}")
}
