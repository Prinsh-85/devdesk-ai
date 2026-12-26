# DevDesk AI

**Enterprise Knowledge Base, AI Assistant (RAG), and Support Ticket Platform**

DevDesk AI helps companies store their PDF/DOCX documents in one place, let employees ask an AI assistant questions with exact page citations, and manage IT/HR support tickets — all separated cleanly per company (**multi-tenant SaaS**).

---

## 1. What Each Part Does (In Simple Words)

### User Interface
| Component | Port | What It Does |
| :--- | :--- | :--- |
| **Frontend (React + TypeScript + Tailwind)** | `5173` (local dev) / `3000` (Docker) | The web dashboard for login, company signup, AI chat, knowledge base upload, support tickets, notifications, analytics, and role management. |

### Backend Microservices (Java 21 + Spring Boot 4.2.0 + Spring Cloud 2026.0.0)
| Service | Port | What It Does |
| :--- | :--- | :--- |
| **discovery-server** | `8761` | Service phonebook (Netflix Eureka). Every microservice registers here so they can find each other automatically. |
| **api-gateway** | `8080` | Single front door for the frontend. Checks RS256 JWT login tokens, verifies token state (using Redis cache), enforces API rate limits, and forwards requests to the right service. |
| **auth-service** | `8081` | Handles company creation, user signup/login, password hashing (BCrypt), RS256 JWT + refresh tokens, and dynamic database roles (`ADMIN`, `EMPLOYEE`, `SUPPORT_AGENT`, `SUPER_ADMIN`, or custom roles). Clears Redis token cache whenever a role or user status changes. |
| **document-service** | `8082` | Uploads, lists, downloads, and deletes PDF and DOCX files. Saves actual file bytes in SILO storage, metadata in PostgreSQL, and notifies Kafka. |
| **rag-service** | `8083` | Reads PDFs/DOCX, splits text into chunks, creates vector embeddings using **Google Gemini**, saves vectors in **pgvector**, and answers user questions with document citations using **Groq LLM**. |
| **ticket-service** | `8084` | Manages support tickets (create, assign agent, update status, public replies, internal agent notes) and publishes ticket events to Kafka. |
| **analytics-service** | `8085` | Listens to Kafka ticket/document events to build dashboard KPIs (ticket counts, priority breakdown, average resolution hours, storage used) and caches results in Redis. |
| **notification-service** | `8086` | Listens to Kafka events and creates in-app notifications when a ticket is assigned, commented on, status changes, or a user's roles change. |

### Infrastructure Tools (Docker)
| Tool | Port | What It Does |
| :--- | :--- | :--- |
| **PostgreSQL 17 + pgvector** (`devdesk-postgres`) | `5432` | Main database (`devdesk_db`). Each microservice owns its own schema (`auth_schema`, `document_schema`, `rag_schema`, `ticket_schema`, `analytics_schema`, `notification_schema`) plus vector embeddings. |
| **SILO Object Storage** (`devdesk-minio`) | `9000` (API), `9001` (Web UI) | S3-compatible storage bucket (`devdesk-documents`) where uploaded PDF/DOCX files are saved. |
| **Apache Kafka** (`devdesk-kafka`) | `9092` | Asynchronous message bus so Document, RAG, Ticket, Auth, Analytics, and Notification services react to events without blocking user requests. |
| **Redis** (`devdesk-redis`) | `6379` | Fast in-memory cache for gateway token-state validation, analytics dashboard KPIs, and rate limiting (`/api/rag/**` & `/api/auth/**`). |

---

## 2. How Key Flows Work

1. **Multi-Company Login & Dynamic Roles**
   - When you register a company, `auth-service` creates a new `tenant_id` and starter roles (`ADMIN`, `EMPLOYEE`, `SUPPORT_AGENT`).
   - Admins can create custom roles (like `HR_MANAGER`) and toggle permissions in the **Users & RBAC** screen without changing code.
   - If an admin changes a user's roles or disables an account, `auth-service` increments `tokenVersion`, revokes refresh tokens, deletes the user's Redis token-state cache, and sends a notification via Kafka so stale sessions are logged out immediately.

2. **Knowledge Base & AI Chat (RAG)**
   - Uploading a PDF/DOCX sends the file to SILO, stores metadata in PostgreSQL, and notifies `rag-service`.
   - `rag-service` extracts text, splits it into overlapping chunks, converts chunks into 768-dimension vectors via Gemini (`gemini-embedding-001`), and saves them in `rag_schema.vector_store`.
   - When a user asks a question, `rag-service` searches only that company's (`tenant_id`) vectors and sends matching chunks to Groq LLM to return a grounded answer with page citations.

3. **Support Tickets, Notifications & Analytics**
   - Employees raise tickets and see their own tickets; support agents see assigned tickets; admins see all company tickets.
   - Every ticket creation, assignment, comment, or resolution triggers Kafka events that update `notification-service` and refresh `analytics-service` (evicting that tenant's Redis KPI cache).

---

## 3. Before You Start (Prerequisites)

Make sure you have:
- **Java 21** (`JAVA_HOME` configured)
- **Node.js 22+** and `npm`
- **Docker Desktop** running
- **API Keys**:
  - [Groq API Key](https://console.groq.com/) (for LLM chat answers)
  - [Google Gemini API Key](https://aistudio.google.com/) (for text embeddings)

---

## 4. First-Time Setup (`infrastructure/.env`)

Create your local environment file from the example template:

```powershell
Copy-Item infrastructure\.env.example infrastructure\.env
```

Open `infrastructure\.env` and fill in your passwords and keys (this file is gitignored and never pushed):
- `POSTGRES_DB=devdesk_db`, `POSTGRES_USER=devdesk_user`, `POSTGRES_PASSWORD=...`
- `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`, `S3_BUCKET=devdesk-documents`
- `GROQ_API_KEY=...`
- `GEMINI_API_KEY=...`
- `REDIS_HOST=localhost`, `REDIS_PORT=6379`

---

## 5. How to Run the Project

Pick whichever way fits what you are doing:

### Option A: One-Command Local Startup (Recommended for Development)
Starts Postgres, Kafka, SILO, and Redis in Docker, builds changed backend JARs automatically, launches all 8 Spring Boot services in order, and starts the React dev server (`http://localhost:5173`).

From the project root (`devdesk-ai\`):
```powershell
.\scripts\start-devdesk.ps1
```

Useful flags:
- `.\scripts\start-devdesk.ps1 -SkipBuild` — start fast using existing JARs without rebuilding.
- `.\scripts\start-devdesk.ps1 -Rebuild` — force rebuild all backend JARs before starting.
- `.\scripts\start-devdesk.ps1 -NoFrontend` — start only infrastructure and backend services.

To stop all local Java and React processes started by the script:
```powershell
.\scripts\stop-devdesk.ps1
# Add -StopInfra to also stop Postgres, Kafka, SILO, and Redis containers:
.\scripts\stop-devdesk.ps1 -StopInfra
```
*(Service logs are written to `.logs\`.)*

---

### Option B: Run Everything Inside Docker Containers
Runs infrastructure + all 8 backend microservices + Nginx frontend (`http://localhost:3000`) inside Docker.

> **Important:** Stop any local Java services (IntelliJ / `stop-devdesk.ps1`) using ports `8761` or `8080–8086` first so ports do not clash.

From the `infrastructure\` folder:
```powershell
docker compose --profile app up -d --build
```
Check status or view logs:
```powershell
docker compose --profile app ps
docker compose --profile app logs -f api-gateway auth-service
```
Stop everything:
```powershell
docker compose --profile app down
```

---

### Option C: Infrastructure Only + Debug in IntelliJ
Start only the databases, Kafka, SILO, and Redis:
```powershell
cd infrastructure
docker compose up -d
```
Then run `discovery-server`, `auth-service`, `api-gateway`, and the other services from IntelliJ's Run configurations, and start the frontend:
```powershell
cd frontend
npm install
npm run dev
```

---

## 6. Important URLs

| What | URL |
| :--- | :--- |
| **Frontend (Local Dev / Vite)** | http://localhost:5173 |
| **Frontend (Docker)** | http://localhost:3000 |
| **API Gateway** | http://localhost:8080 |
| **Eureka Dashboard** | http://localhost:8761 |
| **SILO Storage Console** | http://localhost:9001 |

---

## 7. Running Automated Tests

**Backend (per service, example for `auth-service`):**
```powershell
cd backend\auth-service
.\mvnw.cmd test
```

**Frontend (Vitest + production build):**
```powershell
cd frontend
npm test
npm run build
```

GitHub Actions automatically runs tests for all 8 backend services and the frontend build via [ci.yml](.github/workflows/ci.yml).

---

## 8. Useful Folder Map

```text
devdesk-ai/
├── backend/
│   ├── Dockerfile                 # Shared Java 21 multi-stage Docker build
│   ├── discovery-server/          # Eureka service registry (8761)
│   ├── api-gateway/               # Edge routing, JWT/Redis check, rate limiter (8080)
│   ├── auth-service/              # Auth, tenants, dynamic RBAC, Redis eviction (8081)
│   ├── document-service/          # PDF/DOCX upload & SILO storage (8082)
│   ├── rag-service/               # Extraction, chunking, Gemini embeddings, Groq Q&A (8083)
│   ├── ticket-service/            # Support tickets & comments (8084)
│   ├── analytics-service/         # Tenant KPIs + Redis cache (8085)
│   └── notification-service/      # In-app notifications via Kafka (8086)
├── frontend/                      # React 19 + TypeScript + Vite + Tailwind + Nginx Docker
├── infrastructure/
│   ├── docker-compose.yml         # Infra containers + optional "app" profile
│   ├── .env.example               # Template for required environment variables
│   └── db/                        # PostgreSQL schema & migration scripts
├── scripts/
│   ├── start-devdesk.ps1          # One-command local startup
│   └── stop-devdesk.ps1           # One-command local shutdown
└── .github/workflows/ci.yml       # CI pipeline for all services + frontend
```

---

## 9. Quick Troubleshooting

- **`listen tcp 0.0.0.0:8761: bind` when running Docker `app` profile:**
  A local `discovery-server` is already running on Windows. Stop IntelliJ services (or run `.\scripts\stop-devdesk.ps1`) before running `docker compose --profile app up -d`.
- **Inspect Redis cached keys:**
  ```powershell
  docker exec devdesk-redis redis-cli KEYS "devdesk:*"
  ```
- **Inspect registered users in PostgreSQL:**
  ```powershell
  docker exec -it devdesk-postgres psql -U devdesk_user -d devdesk_db -c "SELECT u.full_name, u.email, u.enabled, t.slug AS tenant FROM auth_schema.users u JOIN auth_schema.tenants t ON t.id = u.tenant_id ORDER BY t.slug, u.email;"
  ```
