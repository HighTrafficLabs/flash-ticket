# Inventory Concurrency Skill

Use this skill for stock or seat contention flows.

Checklist:
1. what happens if multiple users compete for the same inventory?
2. can Redis atomic ops solve this?
3. is DB locking really necessary?
4. what happens on timeout or rollback?

Rules:
- keep contention logic small and explicit
- do not spread inventory mutation across many layers