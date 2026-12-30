# ADR-0003: Configurable model provider, mock fallback, refusal threshold

## Context
Reviewers must be able to run the system without an API key, and the system
must not hallucinate answers without evidence.

## Decision
Embedding/chat sit behind provider interfaces. Default `mock` provider:
deterministic hashing embeddings (lexical similarity) + extractive answers
composed only from cited chunks. Setting `AI_PROVIDER=openai-compatible`
and `AI_API_KEY` switches to a real model; missing key falls back to mock
instead of failing. If the top retrieval score is below
`app.ai.refusal-threshold`, the system refuses explicitly and logs it.
Monthly cost cap returns HTTP 429 instead of silently overspending.

## Consequences
- Mock numbers measure the pipeline, not a real model's quality; README
  reports them as such.
- Threshold is tunable per deployment and evaluated with the fixed set.
