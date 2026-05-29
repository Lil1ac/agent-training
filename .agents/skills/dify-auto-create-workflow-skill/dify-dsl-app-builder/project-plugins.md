# Agent Training Project Plugins

This file records project-specific Dify plugin identifiers and workflow generation conventions for the Agent Training Platform repository.

## MuXi Model Plugin

- Plugin directory: `muxi/`
- Dify model provider: `langgenius/muxi/muxi`
- Default LLM model: `Qwen3-32B`
- Recommended use: `llm`, `agent`, and `parameter-extractor` nodes.

Model selector shape:

```yaml
model:
  completion_params:
    max_tokens: 4096
    temperature: 0.7
    top_p: 0.7
  mode: chat
  name: Qwen3-32B
  provider: langgenius/muxi/muxi
```

Agent node `model.value` must also include:

```yaml
model: Qwen3-32B
model_type: llm
type: model-selector
```

When uncertain about supported parameters, check:

- `muxi/provider/muxi.yaml`
- `muxi/models/llm/Qwen3-32B.yaml`

## Amap Map Tool Plugin

- Plugin directory: `amap-map-tool/`
- Dify tool provider: `langgenius/amap_map_tool/amap_map`
- `provider_id`: `langgenius/amap_map_tool/amap_map`
- `provider_name`: `langgenius/amap_map_tool/amap_map`
- `provider_type`: `builtin`

Available tools:

| Tool | Purpose | Parameters |
|---|---|---|
| `search_places` | Search POIs such as attractions, restaurants, hotels, and business areas. | `keywords`, optional `city`, optional `limit` |
| `weather` | Query weather by city name or adcode. | `city` |
| `geocode` | Convert address or landmark to longitude/latitude. | `address`, optional `city` |
| `directions` | Plan route between two coordinates. | `origin`, `destination`, optional `mode`, optional `city`, optional `cityd` |

Before generating a tool node, verify exact parameter names in:

- `amap-map-tool/tools/search_places.yaml`
- `amap-map-tool/tools/weather.yaml`
- `amap-map-tool/tools/geocode.yaml`
- `amap-map-tool/tools/directions.yaml`

Weather output note:

- `weather_text` and `temperature` are normalized fields provided by this project's plugin, not raw top-level fields guaranteed by Amap's forecast response.
- Amap live weather commonly returns `lives[].weather` and `lives[].temperature`.
- Amap forecast weather commonly returns `forecasts[].casts[]` with `dayweather`, `nightweather`, `daytemp`, and `nighttemp`.
- The plugin should derive `weather_text` and `temperature` from the first forecast cast when live fields are absent.

Search output note:

- `places` is the normalized array field. It may be derived from Amap/MCP fields such as `pois`, `places`, `results`, or `result`.
- `summary` is a project plugin convenience field. It should include representative POI names, not only a generic count, because teaching DSLs often pass `summary` into LLM context.

Directions output note:

- `route_summary`, `distance`, `duration`, and `steps` are normalized plugin fields.
- Driving/walking/cycling responses usually expose `route.paths[].distance`, `route.paths[].duration`, and `route.paths[].steps`.
- Transit responses may expose `route.transits[]` and nested `segments`; summaries should degrade gracefully to route steps when distance or duration is absent.

Tool node base shape:

```yaml
data:
  provider_id: langgenius/amap_map_tool/amap_map
  provider_name: langgenius/amap_map_tool/amap_map
  provider_type: builtin
  tool_node_version: '2'
  type: tool
```

Example `search_places` parameters:

```yaml
tool_name: search_places
tool_parameters:
  city:
    type: mixed
    value: '{{#normalize_params.destination#}}'
  keywords:
    type: mixed
    value: '{{#normalize_params.attraction_keyword#}}'
  limit:
    type: constant
    value: 8
```

Example `directions` parameters:

```yaml
tool_name: directions
tool_parameters:
  origin:
    type: mixed
    value: '{{#origin_geocode.location#}}'
  destination:
    type: mixed
    value: '{{#destination_geocode.location#}}'
  mode:
    type: mixed
    value: '{{#normalize_params.transport_mode#}}'
  city:
    type: mixed
    value: '{{#normalize_params.destination#}}'
  cityd:
    type: mixed
    value: '{{#normalize_params.destination#}}'
```

## Workflow DSL Storage

Do not put generated DSL files in the repository root.

Use:

```text
dify-workflows/<app-slug>/
```

Recommended file names:

```text
dify-workflows/<app-slug>/<app-slug>-workflow.yml
dify-workflows/<app-slug>/<app-slug>-remote-export.yml
dify-workflows/<app-slug>/<app-slug>-backup-YYYYMMDD-HHMMSS.yml
```

For the travel agent workflow:

```text
dify-workflows/travel-agent/travel-agent-workflow.yml
dify-workflows/travel-agent/travel-agent-remote-export.yml
```

## Teaching Workflow Style

When the workflow is meant for student practice, prefer explicit orchestration over a single all-in-one Agent node.

Good teaching pattern:

```text
start
-> parameter-extractor
-> code
-> parallel tool nodes
-> template-transform
-> llm
-> optional review llm
-> end
```

Use separate tool nodes when students should practice:

- variable passing
- tool parameter mapping
- branching or parallel retrieval
- code cleanup/normalization
- template aggregation
- LLM generation from grounded context

Use a single `agent` node only when the teaching goal is function calling / autonomous tool use rather than workflow graph composition.

## Local Dify Admin API Notes

For local Docker Dify, Admin API requires these values to be loaded inside the `api` container:

```env
ADMIN_API_KEY_ENABLE=true
ADMIN_API_KEY=<admin-key>
```

In this repository, `dify/docker/.env` can contain those values, but the compose service must still pass them into the `api` container. If `ADMIN_API_KEY` is not visible inside the container, add explicit environment entries in `dify/docker/docker-compose.override.yaml`.

After recreating the `api` container, restart `nginx` if the Dify frontend returns 502. Nginx may cache the old `api` container IP.

Useful checks:

```powershell
docker compose exec api sh -lc "python - <<'PY'
import os
print(os.environ.get('ADMIN_API_KEY_ENABLE'))
print(bool(os.environ.get('ADMIN_API_KEY')))
PY"
```

```powershell
Invoke-WebRequest -Uri http://localhost:81/console/api/system-features -UseBasicParsing
```

## Verification Checklist

After importing DSL into Dify and re-exporting it, verify:

- expected start variables exist
- expected node types exist
- `langgenius/muxi/muxi` and `Qwen3-32B` exist when MuXi is used
- `langgenius/amap_map_tool/amap_map` exists when Amap tools are used
- expected tool names exist: `search_places`, `weather`, `geocode`, `directions`
- final output variable exists
- the Dify frontend can open the draft workflow without API 502
