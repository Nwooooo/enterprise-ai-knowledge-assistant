# Enterprise AI Knowledge Base & Ticket Assistant

**Permission-aware RAG Q&A with citations, explicit refusal, ticket drafting,
and built-in evaluation + cost tracking.** Built as a portfolio piece by
John Price (remote full-stack developer & project delivery specialist).

> 企业 AI 知识库与工单助手：带权限过滤、引用来源、拒答机制、工单草稿辅助，
> 以及效果评估与成本统计的完整落地，而不是只调一个聊天接口。

## What it does / 核心功能

- **Knowledge bases & documents** — upload PDF / Word / Markdown, async
  parsing → chunking → embedding; content-hash dedupe, version bump on
  update, old chunks cleaned, failed indexing retryable.
  知识库/文档/版本管理，上传后异步解析、分块、向量化；相同内容不重复入库，
  更新自动清理旧分块，失败可重试。
- **Permission filtering at retrieval time** — chunks carry department/role
  visibility; restricted chunks are dropped *before* ranking, so they are
  never scored, cited, logged, or sent to the model (ADR-0001).
  权限过滤发生在检索阶段，而不是生成答案后再遮挡。
- **Cited answers & refusal** — every answer lists source document, page and
  similarity; below the evidence threshold the system refuses explicitly.
  每个答案可追溯引用；无依据时明确拒答。
- **Ticket assistant** — retrieves knowledge under the agent's permissions and
  drafts a handling suggestion + reply; humans always send/close (ADR-0004).
  工单助手只生成建议与草稿，发送必须人工确认。
- **Evaluation & cost** — fixed 30-question set (22 answerable, 8
  refusal/permission cases), citation hit rate, refusal accuracy, latency,
  token cost, monthly cost cap (HTTP 429), QA logs with user feedback.
  内置 30 条评估问题、引用命中率、拒答准确率、延迟与 Token 成本记录。

## Measured results (demo set, mock provider)

Measured locally on the bundled fictional demo data with the deterministic
mock provider (lexical hashing embeddings + extractive answers). These
numbers measure the **pipeline**, not a real LLM's quality:

| Metric | Result |
|---|---|
| Citation hit rate | 90.9% (20/22) |
| Refusal accuracy | 87.5% (7/8) |
| Avg latency | ~10 ms |
| Backend tests | 6/6 passing |

> 以上为演示数据 + Mock 模型下的实测结果，不代表真实大模型效果；
> 配置真实模型后请用同一评估集重新测量，不要凭感觉调参。

## Quick start / 本地运行

Zero-dependency mode (H2 + mock AI, no API key):

```bash
cd backend && mvn spring-boot:run        # http://localhost:8080
cd frontend && npm install && npm run dev # http://localhost:5173
```

Docker (PostgreSQL + pgvector profile):

```bash
docker compose up --build   # frontend http://localhost:5173, backend :8080
```

Real model (OpenAI-compatible API):

```bash
AI_PROVIDER=openai-compatible AI_API_KEY=sk-... \
AI_BASE_URL=https://api.openai.com/v1 mvn spring-boot:run
```

## Demo accounts / 演示账号

Password for all: `demo1234`

| Username | Role | Department | Sees |
|---|---|---|---|
| admin | ADMIN | OPS | everything |
| manager | MANAGER | SUPPORT | support KB + admin stats |
| agent | AGENT | SUPPORT | support KB only |
| employee | EMPLOYEE | SALES | support + sales discount doc |
| hr | EMPLOYEE | HR | support + HR policy doc |

Try: ask as `agent` “年假入职满5年有几天？” → refused (HR doc filtered at
retrieval). Ask as `hr` → answered with citation.

## Architecture / 架构

```
React + TypeScript (Vite)
        │  JWT
Spring Boot 3.4 / Java 21
  ├─ Security: JWT + role/department principal
  ├─ DocumentService: PDF/Word/Markdown parse → chunk → embed (async)
  ├─ RagService: permission-filtered retrieval → cited answer / refusal
  ├─ TicketService: AI draft + explicit status state machine
  └─ EvalService: fixed question set → hit rate / refusal / latency / cost
MyBatis-Plus → H2 (default) / PostgreSQL + pgvector (Docker profile)
AI providers: mock (deterministic, offline) | openai-compatible (configurable)
```

Key decisions are recorded in `docs/adr/` (permission filtering, vector
storage, provider/refusal, draft-only tickets).

## Honest boundaries / 已知边界

- Mock embeddings are lexical, not semantic; mock answers are extractive.
- Default profile computes cosine similarity in the service layer;
  pgvector HNSW retrieval is the documented scaling step (ADR-0002).
- No public online demo yet; run locally or via Docker Compose.
- All demo data is fictional; no real customer data, keys, or metrics.

## Tests / 测试

```bash
cd backend && mvn test     # citations, refusal, permission, dedupe/update,
                           # ticket state machine, eval set
cd frontend && npm run build
```

## License

MIT
