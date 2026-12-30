# ADR-0004: Ticket assistant drafts only, humans send

## Context
Auto-replying to customers from an LLM is a high-risk action.

## Decision
The assistant retrieves knowledge under the agent's permissions and writes
`ai_suggestion` / `ai_draft_reply` on the ticket. Status transitions follow
an explicit state machine; sending a reply or closing a ticket always
requires a human action in the UI/API.

## Consequences
- AI value (draft speed, citations) without autonomous customer contact.
- Draft quality is measurable via QA logs and feedback.
