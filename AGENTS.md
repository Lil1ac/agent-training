# AGENTS.md

This file provides guidance to Codex (Codex.ai/code) when working with code in this repository.

## Project Overview

Agent 实训平台 (Agent Training Platform) is a full-stack educational platform for teaching AI Agent development based on Dify. It provides task management, workflow editing, experiment execution, and audit trails for both students and teachers.

**Tech Stack:**
- **Frontend**: Vue 3, Vite 7, TypeScript, Pinia, Vue Router, Element Plus, Vue Flow, Tailwind CSS 4, ECharts
- **Backend**: Java 17, Spring Boot 3.2, Spring Cloud 2023, Spring Cloud Alibaba (Nacos), MyBatis-Plus, MapStruct-Plus
- **Data**: PostgreSQL, Redis
- **External**: Dify (Console API + Published Service API)

## Build Commands

### Frontend (agent-training-web/)

```bash
# Install dependencies
pnpm install

# Development server
pnpm dev

# Build for production
pnpm build

# Preview production build
pnpm preview
```

### Backend (agent-training-backend/)

```bash
# Build all modules
mvn clean install

# Build specific module with dependencies
mvn clean install -pl agent-training-service/service-gateway -am

# Run a service (with dev profile)
mvn -f agent-training-service/service-gateway/pom.xml spring-boot:run -Dspring.profiles.active=dev
```

## Development Environment

### Start Local Infrastructure

```bash
# In project root - starts PostgreSQL (5434), Redis (16379), Nacos (8848)
docker-compose up -d
```

### Run Backend Services

Activate the `dev` profile for local development:
- **IDE**: Add `-Dspring.profiles.active=dev` to VM options
- **Command line**: `set SPRING_PROFILES_ACTIVE=dev` (Windows) or `export SPRING_PROFILES_ACTIVE=dev` (Linux/Mac)

Start services in order:
1. Ensure Nacos is running (via docker-compose)
2. Start service-gateway (port 8080) - or start all services
3. Other services register automatically

### Run Frontend

```bash
cd agent-training-web
pnpm dev  # Default http://localhost:5173
```

## Git Branch and Deployment Workflow

Use the following branch model for every development and deployment cycle:

- `main`: production/demo branch. Only keep code that is ready to show to the teacher and safe to deploy to the server.
- `dev`: local daily development branch. Put all real development progress here, including finished work that should not be reported yet.
- `feature/*`: optional short-lived branch for a single larger feature. Merge it into `dev` after the feature is done.
- `report-*`: temporary report/release candidate branch. Use it when `dev` contains some work that should not be shown yet.

Default rules:

1. Do not develop directly on `main`.
2. Commit normal development work to `dev`.
3. Deploy from `main` by default.
4. If all current `dev` changes can be reported, merge `dev` into `main`, verify, then deploy `main`.
5. If only part of `dev` can be reported, create a `report-*` branch from `main`, cherry-pick only the commits that should be shown, verify that branch, then merge it into `main` for deployment.
6. Never cherry-pick or merge work that should be saved for a later report, such as unfinished tool-node MCP/plugin integrations.

Typical partial-report flow:

```bash
git checkout main
git checkout -b report-YYYY-MM-topic
git log --oneline dev
git cherry-pick <commit-to-report-1>
git cherry-pick <commit-to-report-2>

# verify the report branch, then publish it to main
git checkout main
git merge report-YYYY-MM-topic
```

If a commit mixes reportable and non-reportable work, do not cherry-pick it directly. Split the work first or cherry-pick with `-n`, remove the non-reportable files, then commit only the reportable part.

## Architecture Overview

### Backend Structure (Maven Multi-Module)

```
agent-training-backend/
├── agent-training-common/          # Shared entities, utils, pagination (PageResult<T>)
├── agent-training-infrastructure/  # Dify SDKs
│   ├── agent-training-dify-console-sdk/     # Console API (Cookie/CSRF auth)
│   └── agent-training-dify-published-sdk/   # Published API (API Key auth)
├── agent-training-api/             # Feign clients and DTOs for inter-service communication
└── agent-training-service/         # Microservices
    ├── service-gateway (8080)      # Gateway, unified entry
    ├── service-task (8081)         # Task management, Dify app management
    ├── service-execution (8083)    # Execution audit, trace tracking
    ├── service-lab (8084)          # Student workflows, EXPERIMENT/STANDARD modes, App Pool
    ├── service-user (8086)         # Users, audit logs
    └── service-dify-admin (8088)   # Dify console capabilities (apps, knowledge base)
```

### Frontend Structure

```
agent-training-web/src/
├── views/              # Pages (dashboard, workflow editor, execution trace, etc.)
├── components/         # Components (Vue Flow nodes, experiment analysis, etc.)
├── layout/             # Layouts (StudentLayout, TeacherLayout, MainLayout)
├── router/             # Route definitions
├── api/                # API client functions
├── stores/             # Pinia stores
└── style.css           # CSS variables (single source of truth for theming)
```

### Key Architectural Patterns

#### 1. Dify SDK Usage (CRITICAL)

**Business code MUST only use Client classes, never Feign or Manager directly:**

```java
// Console SDK (Cookie/CSRF auth)
@Autowired
private DifyAppClient difyAppClient;        // App CRUD, API Key management
@Autowired
private DifyWorkflowClient difyWorkflowClient;  // Draft sync, Draft Run

// Published SDK (API Key auth)
@Autowired
private DifyAppWorkflowClient difyAppWorkflowClient;  // Workflow run (blocking/stream)
@Autowired
private DifyAppInfoClient difyAppInfoClient;          // App info/parameters
@Autowired
private DifyAppFilesClient difyAppFilesClient;        // File upload
```

Package conventions:
- Console SDK: `com.dify.infra.console.*`
- Published SDK: `com.dify.infra.app.*`

#### 2. Workflow Save/Execute Architecture

**Save Strategy (Full Pass-through):**
- Frontend is the single source of truth for workflow JSON
- Backend stores `graph_data` (jsonb) directly without parsing/merging
- No DSL manipulation on backend

**Execute Strategy (Sync-Before-Run):**
```
1. User clicks Run
2. Fetch current Draft Hash from Dify
3. Inject Hash into local workflow JSON
4. Call Dify update-draft API (sync local to Dify)
5. Call Dify run API to execute
```

#### 3. App Pool Architecture

Dify apps are dynamically allocated from a pool instead of fixed per student:

```
Allocate from Pool → Sync Draft → Execute → Release to Pool
```

Key classes:
- `WorkflowAppPoolService` - Pool allocation/release logic
- `WorkflowRunLockManager` - Redis-based run mutex
- `RunningWorkflowRegistry` - Runtime execution tracking

#### 4. Training Modes

**EXPERIMENT (自由实验):**
- Students edit workflows freely in Vue Flow canvas
- Dynamic workflow + App Pool allocation
- Runs student-edited graph via Draft Run
- Redis lock ensures single concurrent run per student

**STANDARD (标准演练):**
- Same dynamic workflow approach as EXPERIMENT
- Adds step protocol constraints for teaching
- Maintains `student_workflow` (mode='standard') with progress (current_step_index, completed_steps)
- Execution associated with `workflow_id` + `execution_mode='standard'` for audit

#### 5. Frontend Styling

All styling MUST use CSS variables from `style.css`:
- Thinking chain: `--think-bg`, `--think-border`, `--think-title-bg`
- Node cards: `--node-card-radius`, `--node-card-border`, `--node-type-*`
- Status colors: `--status-success-*`, `--status-fail-*`, `--status-running-*`
- Context blocks: `--context-user-bg`, `--context-knowledge-bg`

Never hardcode colors in components.

## Gateway Routes

Key API prefixes routed through Gateway (port 8080):
- `/api/app/**` - Dify app management
- `/api/task/**` - Task management
- `/api/student-workflow/**` - Student workflows
- `/api/standard-training/**` - Standard training mode
- `/api/executions/**` - Execution audit
- `/api/users/**` - User management

## Debugging Common Issues

**404 errors:**
- Verify request goes through Gateway (port 8080)
- Check route matches gateway configuration
- Verify service is registered in Nacos

**401/403 errors:**
- Console SDK: Check Redis auth cache, Dify login credentials
- Published SDK: Verify API Key is valid and passed in `Authorization: Bearer`

**Service not found:**
- Confirm Nacos is running and accessible
- Check `NACOS_SERVER` environment variable (default: 127.0.0.1:8848)
- Verify service name matches gateway route `lb://service-name`

**Concurrent execution errors:**
- Check Redis lock status via `WorkflowRunLockManager`
- Use preflight check endpoint before initiating SSE streams
- Clear stale locks via App Pool monitor if needed

## Code Conventions

- **Java**: 17, 4-space indent, LF line endings
- **Naming**: Classes (PascalCase), methods/variables (camelCase), constants (UPPER_SNAKE_CASE)
- **Object mapping**: Use MapStruct-Plus (`@AutoMapper`), never manual set/BeanUtils
- **Pagination**: Always use `PageResult<T>` with `items`, `total`, `page`, `pageSize`
- **Logging**: Use SLF4J, include context, never log sensitive data (passwords, full API keys)

## Documentation References

- `docs/README.md` - Full documentation index
- `agent-training-backend/docs/DEVELOPER_GUIDE.md` - Backend development guide
- `agent-training-backend/docs/architecture/workflow-architecture.md` - Workflow architecture
- `agent-training-backend/docs/architecture/ARCH_PRINCIPLES.md` - Architecture principles
