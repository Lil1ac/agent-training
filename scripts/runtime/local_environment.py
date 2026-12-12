"""Windows 本地隔离验证环境。数据只写专用 PostgreSQL，Dify 使用已有真实工作区。"""

import json, os, pathlib, re, shutil, socket, subprocess, sys, time, uuid, zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
CACHE = ROOT / os.environ.get('AGENT_VERIFICATION_CACHE', '.cache/runtime-verification')
BACKEND = ROOT / os.environ.get('AGENT_VERIFICATION_BACKEND', 'agent-training-backend')
STATE = CACHE / 'state.json'
PORT_OFFSET = int(os.environ.get('AGENT_VERIFICATION_PORT_OFFSET', '0'))
FULL_STACK = os.environ.get('AGENT_VERIFICATION_FULL_STACK') == 'true'
SERVICE_PORTS = {'task': 18081, 'execution': 18083, 'lab': 18084}
if os.environ.get('AGENT_VERIFICATION_LAB_PEER') == 'true':
    SERVICE_PORTS['lab-peer'] = 18085
if FULL_STACK:
    SERVICE_PORTS.update({'user': 18086, 'dify-admin': 18088, 'gateway': 18080})


def url(port):
    return f'http://127.0.0.1:{port + PORT_OFFSET}'

def docker(*args, data=None):
    result = subprocess.run(['docker', *args], input=data, text=True, encoding='utf-8', capture_output=True)
    if result.returncode:
        # run 参数中有环境凭据，不让 CalledProcessError 回显完整命令。
        raise RuntimeError(f'Docker {args[0]} failed (exit {result.returncode}); inspect the named verification container')
    return result.stdout.strip()

def inspect(name):
    return json.loads(docker('inspect', name))[0]

def env_of(info):
    return dict(item.split('=', 1) for item in info['Config']['Env'])

def sql(statement):
    assert re.fullmatch(r'agent-run-verification-[0-9a-f]{8}', state['postgres'])
    return docker('exec', '-i', state['postgres'], 'psql', '-U', 'postgres', '-d', 'verification', '-At', '-v', 'ON_ERROR_STOP=1', data=statement)


def stop_owned_process(pid, marker):
    # PID 可能已复用，核对命令行仍包含本仓库的验证启动参数后才停止进程树。
    quoted = marker.replace("'", "''")
    command = (f"$p = Get-CimInstance Win32_Process -Filter 'ProcessId={int(pid)}'; "
               f"if ($p -and $p.CommandLine.Contains('{quoted}')) {{ taskkill /PID {int(pid)} /T /F | Out-Null }}")
    subprocess.run(['powershell', '-NoProfile', '-Command', command], check=True, capture_output=True)


def stop_services():
    for name, pid in state.get('pids', {}).items():
        stop_owned_process(pid, str(CACHE / f'libs-{name}'))
    state['pids'] = {}
    STATE.write_text(json.dumps(state), encoding='utf-8')

def start_services(names=None):
    selected = {name: SERVICE_PORTS[name] for name in (names or SERVICE_PORTS)}
    assert not any(name in state.get('pids', {}) for name in selected), 'Run stop before restarting verification services'
    dify_env = env_of(inspect('docker-api-1'))
    platform_env = dict(line.strip().split('=', 1) for line in (ROOT / '.env').read_text(encoding='utf-8-sig').splitlines() if line.strip() and not line.startswith('#') and '=' in line)
    common = {
        'SPRING_PROFILES_ACTIVE': 'verification', 'SPRING_CLOUD_NACOS_CONFIG_ENABLED': 'false',
        'SPRING_CLOUD_NACOS_DISCOVERY_ENABLED': 'false', 'SPRING_CLOUD_DISCOVERY_ENABLED': 'false',
        'SPRING_DATASOURCE_URL': f"jdbc:postgresql://127.0.0.1:{state['pg_port']}/verification",
        'SPRING_DATASOURCE_USERNAME': 'postgres', 'SPRING_DATASOURCE_PASSWORD': state['pg_password'],
        'SPRING_DATA_REDIS_HOST': '127.0.0.1', 'SPRING_DATA_REDIS_PORT': '16379',
        'SPRING_DATA_REDIS_PASSWORD': platform_env.get('REDIS_PASSWORD', ''), 'SPRING_DATA_REDIS_DATABASE': '14',
        'DIFY_SNAPSHOT_RUNTIME_URL': state.get('engine_url', 'http://127.0.0.1:5001'),
        'DIFY_SNAPSHOT_RUNTIME_TOKEN': dify_env['AGENT_TRAINING_SNAPSHOT_TOKEN'],
        'DIFY_AUTH_EMAIL': 'unused@example.test', 'DIFY_AUTH_PASSWORD': 'unused',
        'DIFY_CONSOLE_URL': 'http://127.0.0.1:81', 'DIFY_API_URL': 'http://127.0.0.1:81/v1',
        'SPRING_CLOUD_OPENFEIGN_CLIENT_CONFIG_DEFAULT_CONNECTTIMEOUT': '1000',
        'SPRING_CLOUD_OPENFEIGN_CLIENT_CONFIG_DEFAULT_READTIMEOUT': '2000',
        'SERVER_ADDRESS': '127.0.0.1', 'SPRING_JMX_ENABLED': 'false',
    }
    common.update(state.get('overrides', {}))
    # 专用测试密钥只用于隔离进程及测试客户端，不继承日常平台的签名密钥。
    common['JWT_SECRET'] = state.setdefault('jwt_secret', uuid.uuid4().hex + uuid.uuid4().hex)
    config = {'spring.cloud.openfeign.client.config': {
        'taskClient': {'url': url(18081)},
        'executionClient': {'url': state.get('audit_url', url(18083))},
        'knowledgeAccessClient': {'url': url(18088)},
        'difyAdminClient': {'url': url(18088)},
        'platformModelClient': {'url': url(18088)},
        'taskAuthoringClient': {'url': url(18084)},
        'userClient': {'url': url(18086)},
        'auditClient': {'url': url(18086)},
    }}
    if FULL_STACK:
        # 测试网关仍使用真实路由，只将服务发现地址替换为隔离服务的回环地址。
        routes = [
            ('task', '/agent/api/task/**,/agent/api/admin/tasks/**'),
            ('lab', '/agent/api/lab/**,/agent/api/admin/student-workflows/**'),
            ('execution', '/agent/api/executions/**,/agent/api/execution-trace/**,/agent/api/admin/execution-traces/**,/agent/api/admin/execution-snapshots/**'),
            ('user', '/agent/api/users/**,/agent/api/auth/**,/agent/api/sso/**,/agent/api/audit/**,/agent/api/admin/users/**,/agent/api/admin/audit/**'),
            ('dify-admin', '/agent/api/app/**,/agent/api/knowledge/**,/agent/api/models/**'),
        ]
        config['spring.cloud.gateway.routes'] = [
            {'id': name, 'uri': url(SERVICE_PORTS[name]), 'predicates': ['Path=' + paths]}
            for name, paths in routes]
        config['dify.api.knowledge-api-key'] = common.get('DIFY_API_KNOWLEDGE_API_KEY') or os.environ.get('DIFY_API_KNOWLEDGE_API_KEY') or platform_env.get('DIFY_KNOWLEDGE_API_KEY', '')
        # 本次测试只走本地账号；SSO Bean 仍需要地址才能完成 Spring 初始化。
        config['shui-shan.base-url'] = 'http://127.0.0.1:9'
        config['shui-shan.frontend-url'] = url(18090) + '/agent/'
    common['SPRING_APPLICATION_JSON'] = json.dumps(config)
    for name, base_port in selected.items():
        port = base_port + PORT_OFFSET
        service = 'lab' if name == 'lab-peer' else name
        module = BACKEND / f'agent-training-service/service-{service}'
        libs = CACHE / f'libs-{name}'
        libs.mkdir(exist_ok=True)
        # 本地服务可能占用重打包 JAR；复用明确指定的已解压依赖，项目代码仍取最新 classes。
        dependency_cache = os.environ.get('AGENT_VERIFICATION_LIB_CACHE')
        if dependency_cache:
            sources = list((ROOT / dependency_cache / f'libs-{service}').glob('*.jar'))
            assert sources, f'No dependency jars for {service}'
            for source in sources:
                shutil.copy2(source, libs / source.name)
        else:
            with zipfile.ZipFile(module / f'target/service-{service}-0.0.1-SNAPSHOT.jar') as jar:
                for member in jar.namelist():
                    if member.startswith('BOOT-INF/lib/') and member.endswith('.jar') and not member.split('/')[-1].startswith(('agent-training-', 'service-')):
                        target = libs / pathlib.PurePosixPath(member).name
                        if not target.exists():
                            target.write_bytes(jar.read(member))
        modules = ['agent-training-common', 'agent-training-api', 'agent-training-infrastructure/agent-training-dify-console-sdk', 'agent-training-infrastructure/agent-training-dify-published-sdk']
        cp = [str(module / 'target/classes'), *[str(BACKEND / mod / 'target/classes') for mod in modules], str(libs / '*')]
        management = {}
        if service == 'lab' and os.environ.get('AGENT_VERIFICATION_LAB_MANAGEMENT') == 'true':
            management = {
                'MANAGEMENT_SERVER_ADDRESS': '127.0.0.1', 'MANAGEMENT_SERVER_PORT': str(port + 100),
                'MANAGEMENT_ENDPOINT_WORKFLOWRUNS_ENABLED': 'true',
                'MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE': 'health,workflowruns',
            }
        log = open(CACHE / f'{name}.log', 'w', encoding='utf-8')
        main = 'com.agent.training.dify.DifyAdminApplication' if service == 'dify-admin' else f'com.agent.training.{service}.{service.title()}Application'
        proc = subprocess.Popen(['java', '-Xms128m', '-Xmx512m', '-cp', os.pathsep.join(cp), main, f'--server.port={port}'], env={**os.environ, **common, **management}, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
        state.setdefault('pids', {})[name] = proc.pid
        print(f'{name}: pid={proc.pid} port={port}')
    STATE.write_text(json.dumps(state), encoding='utf-8')
    deadline = time.monotonic()+60
    for port in [p + PORT_OFFSET for p in selected.values()]:
        while True:
            try:
                with socket.create_connection(('127.0.0.1', port), timeout=1):
                    break
            except OSError:
                if time.monotonic() > deadline:
                    raise TimeoutError(f'Port {port} did not start; see {CACHE}')
                time.sleep(.5)
    print('Verification services are listening')

if __name__ == '__main__':
    CACHE.mkdir(parents=True, exist_ok=True)
    state = json.loads(STATE.read_text(encoding='utf-8')) if STATE.exists() else {}
    command = sys.argv[1] if len(sys.argv)>1 else 'help'
    if command == 'prepare':
        assert not state, 'An environment already exists'
        state = {'postgres': 'agent-run-verification-' + uuid.uuid4().hex[:8], 'pg_password': uuid.uuid4().hex}
        docker('run', '-d', '--name', state['postgres'], '-e', 'POSTGRES_DB=verification', '-e', 'POSTGRES_PASSWORD='+state['pg_password'], '-p', '127.0.0.1::5432', '--tmpfs', '/var/lib/postgresql/data', 'postgres:15')
        state['pg_port'] = int(docker('port', state['postgres'], '5432/tcp').rsplit(':', 1)[1])
        STATE.write_text(json.dumps(state), encoding='utf-8')
        print('Created isolated PostgreSQL on', state['pg_port'])
        for _ in range(60):
            try:
                sql('SELECT 1')
                break
            except RuntimeError:
                time.sleep(.5)
        else:
            raise TimeoutError('Verification PostgreSQL did not become ready')
    elif command == 'schema':
        for name in [name for name in SERVICE_PORTS if name not in ('gateway', 'lab-peer')]:
            sql((BACKEND / f'agent-training-service/service-{name}/src/main/resources/schema.sql').read_text(encoding='utf-8'))
        print('Initialized isolated tables')
    elif command == 'migrate':
        sql((ROOT / 'agent-training-backend/agent-training-service/service-lab/src/main/resources/db/migration/V20261112_add_workflow_stop.sql').read_text(encoding='utf-8'))
        print('Applied stop migration to isolated database')
    elif command == 'engine':
        if len(sys.argv)>2:
            state['worker_connections'] = int(sys.argv[2])
            assert 1 <= state['worker_connections'] <= 1024
        # 执行槽位与 HTTP 连接额度独立，比较执行容量时可只调整前者。
        execution_slots = int(sys.argv[3]) if len(sys.argv) > 3 else 4
        if not 1 <= execution_slots <= 64:
            raise ValueError('Execution slots must be between 1 and 64')
        info = inspect('docker-api-1')
        env = env_of(info)
        # 复用真实工作区和插件资源，仅新建私有 API 实例，禁用入口迁移。
        env.update(MIGRATION_ENABLED='false', SERVER_WORKER_AMOUNT='1',
                   AGENT_TRAINING_ENGINE_MAX_CONCURRENT=str(execution_slots),
                   SERVER_WORKER_CONNECTIONS=str(state.get('worker_connections', 64)))
        args = ['run', '-d', '--name', state['postgres']+'-engine', '--network', 'docker_default', '-p', f'127.0.0.1:{15001 + PORT_OFFSET}:5001']
        for key, value in env.items():
            args += ['-e', f'{key}={value}']
        for mount in info['Mounts']:
            args += ['--mount', f"type={mount['Type']},source={mount['Source']},target={mount['Destination']}"]
        args += [os.environ.get('AGENT_VERIFICATION_ENGINE_IMAGE', 'agent-training/dify-run-verification:1.11.2')]
        docker(*args)
        docker('network', 'connect', 'docker_ssrf_proxy_network', state['postgres']+'-engine')
        state['engine_url'] = url(15001)
        STATE.write_text(json.dumps(state), encoding='utf-8')
        print(f'Started verification Dify API on {15001 + PORT_OFFSET} with {execution_slots} execution slots')
    elif command == 'start':
        start_services()
    elif command == 'restart':
        name = sys.argv[2]
        assert name in SERVICE_PORTS
        pid = state.get('pids', {}).pop(name, None)
        if pid:
            stop_owned_process(pid, str(CACHE / f'libs-{name}'))
        STATE.write_text(json.dumps(state), encoding='utf-8')
        start_services([name])
    elif command == 'stop':
        stop_services()
    elif command in ('direct', 'proxied'):
        if command == 'proxied':
            assert state.get('proxy_pid'), 'Start proxy first'
        state['engine_url'] = url(15001 if command == 'direct' else 15002)
        STATE.write_text(json.dumps(state), encoding='utf-8')
    elif command == 'sql':
        print(sql(sys.stdin.read()))
    elif command == 'engine-smoke':
        env = env_of(inspect('docker-api-1'))
        subprocess.run([sys.executable, str(ROOT / 'dify-snapshot-runtime/smoke_engine.py'), '--url', url(15001), '--code-sandbox'], env={**os.environ, 'DIFY_SNAPSHOT_RUNTIME_TOKEN': env['AGENT_TRAINING_SNAPSHOT_TOKEN']}, check=True)
    elif command == 'proxy':
        assert not state.get('proxy_pid'), 'A verification proxy is already recorded'
        log = open(CACHE / 'proxy.log', 'w', encoding='utf-8')
        proc = subprocess.Popen([sys.executable, str(ROOT/'scripts/runtime/fault_proxy.py'), '--port', str(15002 + PORT_OFFSET), '--upstream', url(15001)], cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
        state['proxy_pid'] = proc.pid
        state['engine_url'] = url(15002)
        STATE.write_text(json.dumps(state), encoding='utf-8')
        print('Started loopback fault proxy', proc.pid)
    elif command == 'verify':
        env = env_of(inspect('docker-api-1'))
        subprocess.run([sys.executable, str(ROOT/'scripts/runtime/verify_run_chain.py'), '--postgres', state['postgres'], '--lab', url(18084), '--proxy', url(15002), '--engine', url(15001), *sys.argv[2:]], env={**os.environ, 'JWT_SECRET': state['jwt_secret'], 'DIFY_SNAPSHOT_RUNTIME_TOKEN': env['AGENT_TRAINING_SNAPSHOT_TOKEN']}, check=True)
    elif command in ('remove-engine', 'cleanup'):
        assert re.fullmatch(r'agent-run-verification-[0-9a-f]{8}', state['postgres'])
        if command == 'cleanup':
            stop_services()
            if state.get('proxy_pid'):
                stop_owned_process(state['proxy_pid'], str(ROOT/'scripts/runtime/fault_proxy.py'))
        names = docker('ps', '-a', '--format', '{{.Names}}').splitlines()
        owned = [state['postgres']+'-engine']
        if command == 'cleanup':
            owned.append(state['postgres'])
        for name in owned:
            if name in names:
                docker('rm', '-f', name)
        if command == 'cleanup':
            STATE.unlink()
        print('Removed only the named verification resources')
    else:
        print('Commands: prepare, schema, migrate, engine [connections] [execution-slots], start, restart <service>, stop, proxy, direct, proxied, engine-smoke, verify [args], remove-engine, cleanup')
