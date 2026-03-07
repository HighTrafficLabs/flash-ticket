---
description: Review changed files for race conditions, scalability risks, and missing tests
---

When invoked:
1. inspect git diff first
2. identify reservation, inventory, or payment behavior changes
3. check duplicate-processing risk
4. check missing regression tests
5. check obvious performance or observability gaps
6. return:
   - required fixes
   - important risks
   - optional improvements