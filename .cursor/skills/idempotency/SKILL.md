# Idempotency Skill

Use this skill when implementing any public write API.

Checklist:
1. can the client send the same request twice?
2. should an idempotency key be required?
3. what is the replay window?
4. how will duplicate success/failure be returned?

Rules:
- reservation and order creation APIs must consider idempotency
- keep duplicate protection explicit and testable