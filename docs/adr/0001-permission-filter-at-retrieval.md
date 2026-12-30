# ADR-0001: Permission filtering at retrieval time

## Context
Enterprise knowledge bases mix public SOPs with department-restricted
documents (HR policy, sales discount authority). Filtering after answer
generation leaks restricted content through citations, snippets and logs.

## Decision
Every chunk denormalizes its document's `visible_departments` /
`visible_roles`. Retrieval drops non-visible chunks **before** similarity
ranking, so restricted text is never scored, cited, logged, or sent to the
model. ADMIN bypasses; empty visibility lists mean "visible to all".

## Consequences
- Permission tests can assert on retrieval results directly.
- Visibility changes require re-indexing the document (chunk copies update).
- Slight storage duplication, acceptable at this scale.
