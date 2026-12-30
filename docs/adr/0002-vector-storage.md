# ADR-0002: Vector storage — portable column now, pgvector in Docker profile

## Context
The demo must run with zero dependencies (H2, no API key), while the
production shape is PostgreSQL + pgvector.

## Decision
Embeddings are stored as a portable text column and cosine similarity is
computed in the service layer for the default profile. The Docker Compose
profile runs `pgvector/pgvector:pg16`; migrating retrieval to
`ORDER BY embedding <=> ?` with an HNSW index is a contained change inside
`RagService.retrieve` and does not affect APIs or permission filtering.

## Consequences
- Zero-dependency local run and deterministic tests.
- In-memory scan is fine for demo-scale corpora; documented as the first
  scaling step, not hidden.
