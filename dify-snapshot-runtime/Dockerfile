FROM langgenius/dify-api:1.11.2

COPY snapshot_bridge.py /app/api/snapshot_bridge.py
COPY graph_engine_bridge.py /app/api/graph_engine_bridge.py
COPY model_registry_bridge.py /app/api/model_registry_bridge.py
COPY knowledge_copy_bridge.py /app/api/knowledge_copy_bridge.py
COPY knowledge_copy_indexing.py /app/api/knowledge_copy_indexing.py
COPY knowledge_content_bridge.py /app/api/knowledge_content_bridge.py
COPY engine_run_context.py /app/api/engine_run_context.py
COPY model_quota.py reserve-model-quota.lua /app/api/
COPY runtime_capacity.py /app/api/runtime_capacity.py
COPY knowledge_index_aliases.py /app/api/knowledge_index_aliases.py
COPY patch_dify.py /tmp/patch_dify.py
RUN /app/api/.venv/bin/python /tmp/patch_dify.py
COPY patch_knowledge_copy.py /tmp/patch_knowledge_copy.py
RUN /app/api/.venv/bin/python /tmp/patch_knowledge_copy.py
