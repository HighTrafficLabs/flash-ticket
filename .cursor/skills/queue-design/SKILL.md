# Queue Design Skill

Use this skill when implementing event entry gating or burst traffic control.

Checklist:
1. separate queue entry from actual reservation creation
2. avoid letting all users hit reservation APIs at once
3. store lightweight queue state in Redis
4. define timeout and expiration behavior
5. keep queue logic independent from payment logic