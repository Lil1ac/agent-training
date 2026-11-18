"""Disposable Dify A/B and Lab. All writes and credentials are confined to this experiment."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import time
from uuid import uuid4

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT/'scripts/runtime'))
import local_deployment as local

STATE = HERE/'stack.private.json'
LOGS = HERE/'container-logs'
LABEL = 'purpose=agent-training-quota-probe'
DAILY_DIFY_DB = 'docker-db_postgres-1'
LAB_SCHEMA = ROOT/'agent-training-backend/agent-training-service/service-lab/src/main/resources/schema.sql'


def save(state):
    STATE.write_text(json.dumps(state, indent=2), encoding='utf-8')


def docker(*args, data=None, env=None):
    r = subprocess.run(['docker', *args],input=data,env=env,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=100)
    if r.returncode:
        LOGS.mkdir(exist_ok=True)
        (LOGS/'command-error.private.txt').write_bytes(r.stdout+r.stderr)
        raise RuntimeError(f'Docker {args[0]} failed, exit={r.returncode}')
    return r.stdout


def name(state, service):
    assert state['prefix'].startswith('agent-quota-') and len(state['prefix'])==20
    return state['prefix']+'-'+service


def launch(state, service, image, parameters, *, env=None, mounts=(), mapped=None, entry=None, own_network=True):
    container=name(state,service)
    args=['run','--detach','--pull','never','--label',LABEL,'--name',container]
    if own_network:
        args+=['--network',name(state,'net'),'--network-alias',service]
    for prev in mounts:
        args+=['--mount',prev]
    if entry:
        args+=['--entrypoint',entry]
    for key in env or {}:
        args+=['-e',key]
    docker(*args,image,*parameters,env={**os.environ,**(env or {})})
    state['containers'].append(service)
    if mapped:
        state['urls'][service]=f'http://{service}:{mapped}'
    save(state)
    print('Started',service,state['urls'].get(service,'isolated network'),flush=True)


def pg(state, db, q):
    return docker('exec','-i',name(state,'postgres'),'psql','-X','-qAt','-v','ON_ERROR_STOP=1',
                  '-U','postgres','-d',db,data=q.encode('utf-8')).decode('utf-8').strip()


def wait_pg(state):
    deadline=time.monotonic()+50
    while time.monotonic()<deadline:
        try:
            docker('exec',name(state,'postgres'),'pg_isready','-h','127.0.0.1','-U','postgres','-d','postgres')
            return
        except RuntimeError:
            time.sleep(.55)
    raise RuntimeError('Isolated PostgreSQL failed readiness')


def boot():
    assert not STATE.exists(), 'Review existing isolated state before starting'
    state={'prefix':'agent-quota-'+secrets.token_hex(4),'db_password':secrets.token_hex(20),
           'lab_password':secrets.token_hex(20),'runtime_token':secrets.token_hex(32),
           'jwt_secret':secrets.token_hex(32),'inner_token':secrets.token_hex(32),
           'dify_key':secrets.token_hex(32),'workspaces':{k:str(uuid4()) for k in ('a','b')},
           'task_id':str(uuid4()),'containers':[],'urls':{}}
    LOGS.mkdir(exist_ok=True)
    save(state)
    docker('network','create','--internal','--label',LABEL,name(state,'net'))
    pg_image=local.inspect(DAILY_DIFY_DB)['Image']
    state['postgres_image']=pg_image
    launch(state,'postgres',pg_image,['-c','shared_buffers=48MB','-c','max_connections=50'],
           env={'POSTGRES_PASSWORD':state['db_password']})
    launch(state,'redis','redis:7',['redis-server','--save','','--appendonly','no'])
    wait_pg(state)
    for db in ('dify_a','dify_b','verification'):
        pg(state,'postgres',f'CREATE DATABASE {db}')
    db_user,db_name=local.database(DAILY_DIFY_DB)
    # 只复制 Dify 的库结构；测试工作区凭据、账号和运行由本轮单独创建。
    ddl=docker('exec',DAILY_DIFY_DB,'pg_dump','--schema-only','--no-owner','--no-privileges',
               '-U',db_user,'-d',db_name).decode('utf-8')
    for engine,wid in state['workspaces'].items():
        pg(state,'dify_'+engine,ddl+f"\nINSERT INTO public.tenants(id,name) VALUES ('{wid}','quota probe {engine}');\n")
    pg(state,'verification',LAB_SCHEMA.read_text(encoding='utf-8-sig'))
    pg(state,'verification',f"""
        CREATE ROLE agent_lab LOGIN NOINHERIT PASSWORD '{state['lab_password']}';
        REVOKE TEMPORARY,CREATE ON DATABASE verification FROM PUBLIC;
        REVOKE CREATE ON SCHEMA public FROM PUBLIC;
        GRANT USAGE ON SCHEMA public TO agent_lab;
        GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA public TO agent_lab;
        GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO agent_lab;
        INSERT INTO lab_run_queue_control(id,max_waiting,max_active) VALUES(1,12,6)
            ON CONFLICT(id) DO UPDATE SET max_waiting=excluded.max_waiting,max_active=excluded.max_active;
    """)
    image=local.inspect('docker-api-1')['Image']
    state['dify_image']=image
    for i,engine in enumerate(('a','b')):
        env={
          'MODE':'api','MIGRATION_ENABLED':'false','SECRET_KEY':state['dify_key'],
          'DB_HOST':'postgres','DB_PORT':'5432','DB_DATABASE':'dify_'+engine,'DB_USERNAME':'postgres',
          'DB_PASSWORD':state['db_password'],'DB_TYPE':'postgresql',
          'REDIS_HOST':'redis','REDIS_PORT':'6379','REDIS_DB':str(i),'REDIS_PASSWORD':'',
          'CELERY_BROKER_URL':f'redis://redis:6379/{5+i}',
          'AGENT_TRAINING_ENGINE_WORKSPACE_ID':state['workspaces'][engine],
          'AGENT_TRAINING_SNAPSHOT_TOKEN':state['runtime_token'],'AGENT_TRAINING_ENGINE_MAX_CONCURRENT':'3',
          'SERVER_WORKER_AMOUNT':'1','SERVER_WORKER_CONNECTIONS':'64','SERVER_WORKER_CLASS':'gevent',
          'WORKFLOW_MAX_EXECUTION_TIME':'45','CHECK_UPDATE_URL':'',
          'STORAGE_TYPE':'opendal','OPENDAL_SCHEME':'fs','OPENDAL_FS_ROOT':'storage',
          'PLUGIN_DAEMON_URL':'http://fixture:47192','PLUGIN_BASED_TOKEN_COUNTING_ENABLED':'false',
          'SSRF_PROXY_HTTP_URL':'','SSRF_PROXY_HTTPS_URL':'','SSRF_PROXY_ALL_URL':'',
        }
        launch(state,'engine-'+engine,image,[],env=env,mapped=5001)
    save(state)


def start_fixture(state):
    entry=HERE/'quota_fixture.py'
    assert entry.is_file()
    launch(state,'fixture',state['dify_image'],[
         '/probe/quota_fixture.py','--bind','0.0.0.0','--port','47192',
         '--engine-a','http://engine-a:5001','--engine-b','http://engine-b:5001',
         '--output','/probe/fixture-logs'],mapped=47192,entry='/app/api/.venv/bin/python',
         env={'JWT_SECRET':state['jwt_secret']},
         mounts=[f'type=bind,source={HERE},target=/probe'])


def start_stubs(state):
    launch(state,'lab-stubs',state['dify_image'],[
         '/probe/lab_probe.py','serve','--bind','0.0.0.0','--port','47193',
         '--task-id',state['task_id'],'--model-url','http://fixture:47192/v1/chat/completions',
         '--output','/probe/stub-logs'],mapped=47193,entry='/app/api/.venv/bin/python',
         env={'JWT_SECRET':state['jwt_secret']},mounts=[f'type=bind,source={HERE},target=/probe'])


def start_lab(state):
    registry=json.loads((ROOT/'.cache/local-runtime-deployment/services.json').read_bytes())
    jar=Path(registry['lab']['jar']).resolve()
    assert jar.is_relative_to(ROOT) and jar.is_file()
    with jar.open('rb') as handle:
        state['lab_jar_sha256']=hashlib.file_digest(handle,'sha256').hexdigest()
    state['lab_jar_path']=jar.relative_to(ROOT).as_posix()
    common={
      'SPRING_PROFILES_ACTIVE':'verification,db-isolated','SPRING_SQL_INIT_MODE':'never',
      'SPRING_CLOUD_NACOS_CONFIG_ENABLED':'false','SPRING_CLOUD_NACOS_CONFIG_IMPORT_CHECK_ENABLED':'false',
      'SPRING_CLOUD_NACOS_DISCOVERY_ENABLED':'false','SPRING_CLOUD_DISCOVERY_ENABLED':'false',
      'SPRING_JMX_ENABLED':'false','SERVER_PORT':'8084','SERVER_ADDRESS':'0.0.0.0',
      'SPRING_DATASOURCE_URL':'jdbc:postgresql://postgres:5432/verification','SPRING_DATASOURCE_USERNAME':'agent_lab',
      'SPRING_DATASOURCE_PASSWORD':state['lab_password'],'SPRING_DATA_REDIS_HOST':'redis','SPRING_DATA_REDIS_DATABASE':'10',
      'JWT_SECRET':state['jwt_secret'],'INTERNAL_SERVICE_TOKEN':state['inner_token'],'DIFY_SNAPSHOT_RUNTIME_TOKEN':state['runtime_token'],
      'WORKFLOW_RUNTIME_ENGINE':'dify-engine','DIFY_SNAPSHOT_RUNTIME_URL':'http://fixture:47192',
      'WORKFLOW_RUN_QUEUE_ENABLED':'true','WORKFLOW_RUN_QUEUE_MAX_ACTIVE':'6','WORKFLOW_RUN_QUEUE_MAX_WAITING':'12',
      'WORKFLOW_RUN_QUEUE_MAX_WAIT_SECONDS':'20','DIFY_ENGINE_TIMEOUT_SECONDS':'35',
      'DIFY_AUTH_EMAIL':'probe@example.invalid','DIFY_AUTH_PASSWORD':'unused','DIFY_CONSOLE_URL':'http://fixture:47192',
      'DIFY_API_URL':'http://fixture:47192/v1',
    }
    common['SPRING_APPLICATION_JSON']=json.dumps({'spring.cloud.openfeign.client.config':{
      key:{'url':'http://lab-stubs:47193'} for key in ('taskClient','executionClient','knowledgeAccessClient','platformModelClient','difyAdminClient')}})
    launch(state,'lab','neo4j:latest',['-Xms16m','-Xmx176m','-Xss384k','-XX:+UseSerialGC',
           '-XX:ActiveProcessorCount=2','-XX:TieredStopAtLevel=1','-Dfile.encoding=UTF-8',
           '-Duser.timezone=Asia/Shanghai','-jar','/lab.jar'],env=common,entry='java',mapped=8084,
           mounts=[f'type=bind,source={jar},target=/lab.jar,readonly'])


def ready(state, subset):
    deadline=time.monotonic()+75
    for key in subset:
        while time.monotonic()<deadline:
            try:
                if key.startswith('engine-'):
                    probe="import os,urllib.request as u; r=u.Request('http://127.0.0.1:5001/internal/agent-training/v1/engine/capacity',headers={'Authorization':'Bearer '+os.environ['AGENT_TRAINING_SNAPSHOT_TOKEN']}); print(u.urlopen(r,timeout=2).read().decode())"
                    response=docker('exec',name(state,key),'/app/api/.venv/bin/python','-c',probe).decode().strip()
                    print(key,'capacity',json.loads(response),flush=True)
                    break
                elif key=='fixture':
                    probe="import urllib.request as u; u.urlopen('http://127.0.0.1:47192/control/stats',timeout=2).read()"
                    docker('exec',name(state,key),'/app/api/.venv/bin/python','-c',probe)
                    break
                elif key=='lab':
                    if b'Started LabApplication' in docker('logs',name(state,key)): break
            except RuntimeError:
                pass
            if not local.inspect(name(state,key))['State']['Running']:
                raise RuntimeError(f'{key} exited')
            time.sleep(.7)
        else:
            raise RuntimeError(f'{key} readiness timeout')


def logs(state):
    for service in state['containers']:
        capture=subprocess.run(['docker','logs','--timestamps',name(state,service)],stdout=subprocess.PIPE,
                               stderr=subprocess.STDOUT,timeout=15)
        (LOGS/(service+'.private.txt')).write_bytes(capture.stdout)


def stop(state):
    # A partial start can exit after Docker creates the container and before the state write.
    candidates=docker('ps','-a','--filter','label='+LABEL,'--format','{{.Names}}').decode().splitlines()
    for candidate in candidates:
        if candidate.startswith(state['prefix']+'-'):
            service=candidate.removeprefix(state['prefix']+'-')
            if service not in state['containers']: state['containers'].append(service)
    logs(state)
    for service in reversed(state['containers']):
        container=name(state,service)
        assert (local.inspect(container)['Config']['Labels'] or {}).get('purpose')==LABEL.split('=',1)[1]
        docker('rm','--force',container)
    docker('network','rm',name(state,'net'))
    STATE.unlink()
    print('Isolated containers removed',flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('action',choices=['boot','engines','fixture','lab','logs','stop'])
    action=parser.parse_args().action
    if action=='boot':
        boot()
    else:
        state=json.loads(STATE.read_bytes())
        if action=='engines': ready(state,('engine-a','engine-b'))
        if action=='fixture':
            if 'task_id' not in state: state['task_id']=str(uuid4())
            start_fixture(state)
            start_stubs(state)
            ready(state,('fixture',))
        if action=='lab':
            start_lab(state)
            ready(state,('lab',))
        if action=='logs': logs(state)
        if action=='stop': stop(state)
