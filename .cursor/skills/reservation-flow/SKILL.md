# Reservation Flow Skill

Use this skill when changing reservation lifecycle.

Expected steps:
1. queue pass
2. temporary hold
3. reservation creation
4. payment attempt
5. confirm or release

Rules:
- keep temporary hold expiration explicit
- avoid mixing notification side effects into core reservation transaction