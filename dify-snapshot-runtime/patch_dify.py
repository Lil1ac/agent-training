"""Apply narrow, version-checked changes to the pinned Dify API image."""

from pathlib import Path


def replace_once(path: str, before: str, after: str) -> None:
    target = Path("/app/api") / path
    source = target.read_text(encoding="utf-8")
    if source.count(before) != 1:
        raise RuntimeError(f"Dify snapshot patch did not match {path}")
    target.write_text(source.replace(before, after), encoding="utf-8")


# Keep the original API entrypoint and migrations.
entrypoint = '    celery = app.extensions["celery"]'
replace_once(
    "app.py",
    entrypoint,
    entrypoint + "\n    from snapshot_bridge import blueprint\n"
    "    from model_registry_bridge import registry_definitions, synchronize_provider\n"
    "    from graph_engine_bridge import (\n"
    "        audio_to_text, graph_running, run_graph, stop_graph, text_to_audio, upload_graph_file, workspace_knowledge_documents,\n"
    "        workspace_knowledge_original, workspace_knowledge_segments, runtime_capacity)\n\n"
    "    blueprint.add_url_rule('/engine/runs/stream', view_func=run_graph, methods=['POST'])\n"
    "    blueprint.add_url_rule('/engine/runs/quota-v1/stream', view_func=run_graph, methods=['POST'])\n"
    "    blueprint.add_url_rule('/engine/capacity', view_func=runtime_capacity)\n"
    "    blueprint.add_url_rule('/engine/users/<uuid:user_id>/running', view_func=graph_running)\n"
    "    blueprint.add_url_rule('/engine/runs/<uuid:task_id>/stop', view_func=stop_graph, methods=['POST'])\n"
    "    blueprint.add_url_rule('/engine/files', view_func=upload_graph_file, methods=['POST'])\n"
    "    blueprint.add_url_rule('/engine/model-registry', view_func=registry_definitions)\n"
    "    blueprint.add_url_rule('/engine/model-registry/providers/<uuid:source_id>', view_func=synchronize_provider, methods=['PUT'])\n"
    "    blueprint.add_url_rule('/engine/knowledge/documents', view_func=workspace_knowledge_documents)\n"
    "    blueprint.add_url_rule('/engine/knowledge/datasets/<uuid:dataset_id>/documents/<uuid:document_id>/original',\n"
    "        view_func=workspace_knowledge_original)\n"
    "    blueprint.add_url_rule('/engine/knowledge/datasets/<uuid:dataset_id>/documents/<uuid:document_id>/segments',\n"
    "        view_func=workspace_knowledge_segments)\n"
    "    blueprint.add_url_rule('/engine/speech/text-to-audio', view_func=text_to_audio, methods=['POST'])\n"
    "    blueprint.add_url_rule('/engine/speech/audio-to-text', view_func=audio_to_text, methods=['POST'])\n"
    "    app.register_blueprint(blueprint)",
)

# The private runtime needs node I/O for the training audit. Public web apps keep
# Dify's reduced event payloads, and execution still uses its regular EndUser scope.
invoke_anchor = '        response = self._request_with_plugin_daemon_response_stream(\n            method="POST",\n            path=f"plugin/{tenant_id}/dispatch/llm/invoke",'
replace_once(
    "core/plugin/impl/model.py", invoke_anchor,
    '        from model_quota import before_llm_call\n'
    '        before_llm_call(plugin_id, provider, model)\n' + invoke_anchor,
)
replace_once(
    "controllers/inner_api/plugin/wraps.py", '            kwargs["payload"] = payload',
    '            from model_quota import bind_plugin_quota\n'
    '            bind_plugin_quota(kwargs.get("tenant_model"), kwargs.get("user_model"))\n'
    '            kwargs["payload"] = payload',
)

replace_once(
    "core/app/apps/base_app_generate_response_converter.py",
    "        if invoke_from in {InvokeFrom.DEBUGGER, InvokeFrom.SERVICE_API}:",
    "        from flask import has_request_context, request\n\n"
    "        engine_request = has_request_context() and request.endpoint == 'agent_training_snapshots.run_graph'\n"
    "        if engine_request or invoke_from in {InvokeFrom.DEBUGGER, InvokeFrom.SERVICE_API}:",
)

# Native workers copy ContextVars. Only the graph and scope supplied by this
# private request bypass the database lookup. Nested Dify Apps still load normally.
replace_once(
    "services/app_generate_service.py",
    "        workflow_service = WorkflowService()",
    "        from engine_run_context import runtime_workflow\n\n"
    "        workflow = runtime_workflow(app_model.id, workflow_id)\n"
    "        if workflow is not None:\n"
    "            return workflow\n\n"
    "        workflow_service = WorkflowService()",
)

for path in ("core/app/apps/workflow/app_generator.py", "core/app/apps/advanced_chat/app_generator.py"):
    replace_once(
        path,
        "        # init queue manager",
        "        from engine_run_context import prepare_runtime_task\n"
        "        prepare_runtime_task(application_generate_entity)\n\n"
        "        # init queue manager",
    )
    replace_once(
        path,
        "        worker_thread.start()",
        "        from engine_run_context import register_runtime_worker\n"
        "        register_runtime_worker(application_generate_entity, worker_thread)\n"
        "        worker_thread.start()",
    )
    replace_once(
        path,
        "                workflow = session.scalar(",
        "                from engine_run_context import runtime_workflow\n\n"
        "                workflow = runtime_workflow(\n"
        "                    application_generate_entity.app_config.app_id,\n"
        "                    application_generate_entity.app_config.workflow_id,\n"
        "                ) or session.scalar(",
    )

chat_generator = "core/app/apps/advanced_chat/app_generator.py"
replace_once(
    "core/workflow/nodes/knowledge_retrieval/knowledge_retrieval_node.py",
    "            results, usage = self._fetch_dataset_retriever(node_data=self._node_data, variables=variables)",
    "            from engine_run_context import runtime_workflow\n"
    "            from knowledge_index_aliases import resolve_knowledge_config, restore_retrieval_sources\n\n"
    "            # Native Dify workflows, including nested apps, already use Dify dataset IDs.\n"
    "            platform_workflow = runtime_workflow(self.app_id, self.workflow_id) is not None\n"
    "            node_data = resolve_knowledge_config(self._node_data) if platform_workflow else self._node_data\n"
    "            results, usage = self._fetch_dataset_retriever(node_data=node_data, variables=variables)\n"
    "            if platform_workflow:\n"
    "                restore_retrieval_sources(results)",
)

replace_once(
    chat_generator,
    "        db.session.refresh(workflow)",
    "        from engine_run_context import runtime_workflow\n\n"
    "        if runtime_workflow(workflow.app_id, workflow.id) is not workflow:\n"
    "            db.session.refresh(workflow)",
)
replace_once(
    chat_generator,
    "                app = session.scalar(select(App).where(App.id == application_generate_entity.app_config.app_id))",
    "                from engine_run_context import runtime_app\n\n"
    "                app_id = application_generate_entity.app_config.app_id\n"
    "                app = runtime_app(app_id) or session.scalar(select(App).where(App.id == app_id))",
)
replace_once(
    "core/app/apps/advanced_chat/app_runner.py",
    "        with Session(db.engine, expire_on_commit=False) as session:\n"
    "            app_record = session.scalar(select(App).where(App.id == app_config.app_id))",
    "        from engine_run_context import runtime_app\n\n"
    "        app_record = runtime_app(app_config.app_id)\n"
    "        if app_record is None:\n"
    "            with Session(db.engine, expire_on_commit=False) as session:\n"
    "                app_record = session.scalar(select(App).where(App.id == app_config.app_id))",
)

replace_once(
    "core/app/apps/workflow_app_runner.py",
    "        elif isinstance(event, GraphRunAbortedEvent):\n"
    "            self._publish_event(QueueWorkflowFailedEvent(error=event.reason or \"Unknown error\", exceptions_count=0))",
    "        elif isinstance(event, GraphRunAbortedEvent):\n"
    "            from core.app.entities.queue_entities import QueueStopEvent\n"
    "            from engine_run_context import runtime_app\n\n"
    "            if runtime_app(self._app_id) and event.reason in {'User requested stop', 'Aborted: User requested stop'}:\n"
    "                self._publish_event(QueueStopEvent(stopped_by=QueueStopEvent.StopBy.USER_MANUAL))\n"
    "            else:\n"
    "                self._publish_event(QueueWorkflowFailedEvent(error=event.reason or \"Unknown error\", exceptions_count=0))",
)
