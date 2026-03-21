#!/usr/bin/env python3
"""Gemini 기반 PR 인라인 코드 리뷰 스크립트."""

import json
import os
import re
import sys
import urllib.error
import urllib.request


def parse_diff(diff_text: str) -> dict[str, list[int]]:
    """diff를 파싱해 파일별 변경된 줄 번호(new file 기준) 목록을 반환한다."""
    files: dict[str, list[int]] = {}
    current_file = None
    current_line = 0

    for line in diff_text.splitlines():
        if line.startswith("+++ b/"):
            current_file = line[6:]
            files[current_file] = []
        elif line.startswith("@@") and current_file is not None:
            match = re.search(r"\+(\d+)", line)
            if match:
                current_line = int(match.group(1)) - 1
        elif current_file is not None:
            if line.startswith("+") and not line.startswith("+++"):
                current_line += 1
                files[current_file].append(current_line)
            elif not line.startswith("-"):
                current_line += 1

    return {f: lines for f, lines in files.items() if lines}


def call_gemini(diff: str, changed_files: dict[str, list[int]], api_key: str) -> dict:
    """Gemini API를 호출해 리뷰 JSON을 반환한다."""
    file_info = "\n".join(
        f"- {path}: 변경된 줄 {lines}" for path, lines in changed_files.items()
    )

    prompt = f"""다음 PR diff를 리뷰해줘. 반드시 아래 JSON 형식으로만 응답해.

**프로젝트 컨텍스트:**
- Spring Boot 4.0, Java 25, Hexagonal Architecture (Ports & Adapters)
- Domain 레이어는 순수 Java — Spring/JPA 어노테이션 금지
- Redis: 대기열(Sorted Set), 멱등성 키, 캐시
- 동시성 안전 필수: 재고 차감, 예매/주문 중복 방지
- 성능: N+1 쿼리, 루프 내 반복 호출 금지

**인라인 코멘트 가능한 파일/줄 목록 (이 줄에만 코멘트 달 것):**
{file_info}

**응답 JSON 형식:**
{{
  "summary": "전체 리뷰 총평 (한국어, 2-3문장. 변경 목적 달성 여부 + 주요 이슈 요약)",
  "comments": [
    {{
      "path": "파일 경로 (위 목록에 있는 것만)",
      "line": <위 목록에 있는 줄 번호 (정수)>,
      "severity": "MUST | SHOULD | NIT",
      "body": "코멘트 내용 (한국어)"
    }}
  ]
}}

**severity 기준:**
- MUST: 버그, 동시성 문제, 보안 이슈 등 머지 전 반드시 수정
- SHOULD: 성능, 설계, 가독성 등 수정 권장하지만 머지 블로킹 아님
- NIT: 사소한 네이밍, 포맷 등 취향 수준의 제안

**엄격한 규칙:**
- 실제 문제가 있는 줄에만 코멘트 — "잘 구현됐습니다" 같은 칭찬 코멘트 금지
- 문제 없으면 comments는 빈 배열
- comments 최대 10개
- path와 line은 반드시 위 목록에 있는 값만 사용

PR diff:
```diff
{diff[:12000]}
```"""

    payload = {
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {"responseMimeType": "application/json", "temperature": 0.2},
    }

    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key={api_key}"
    req = urllib.request.Request(
        url,
        data=json.dumps(payload).encode(),
        headers={"Content-Type": "application/json"},
    )

    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            result = json.loads(resp.read())
    except urllib.error.HTTPError as e:
        error_body = e.read().decode()
        print(f"[Gemini API error] {e.code}: {error_body}")
        raise

    text = result["candidates"][0]["content"]["parts"][0]["text"]
    print(f"[Gemini raw response]\n{text}\n")
    return json.loads(text)


def post_review(
    pr_number: str, repo: str, token: str, review_data: dict, changed_files: dict
) -> None:
    """GitHub PR Review API로 인라인 코멘트를 게시한다."""
    valid_comments = []
    for c in review_data.get("comments", []):
        path = c.get("path", "")
        line = c.get("line")
        if path not in changed_files:
            print(f"[skip] {path} not in changed files")
            continue
        if line not in changed_files[path]:
            available = changed_files[path]
            line = min(available, key=lambda x: abs(x - line))
            print(f"[adjust] line corrected to {line} for {path}")

        severity = c.get("severity", "NIT")
        valid_comments.append(
            {"path": path, "line": line, "side": "RIGHT", "body": f"[{severity}] {c['body']}"}
        )

    summary = review_data.get("summary", "")
    body = (
        f"## 🤖 AI 코드 리뷰 (Gemini 2.0 Flash)\n\n"
        f"{summary}\n\n"
        f"---\n"
        f"> AI 리뷰는 참고용입니다. 최종 판단은 리뷰어가 합니다."
    )

    payload = {"body": body, "event": "COMMENT", "comments": valid_comments}

    url = f"https://api.github.com/repos/{repo}/pulls/{pr_number}/reviews"
    req = urllib.request.Request(
        url,
        data=json.dumps(payload).encode(),
        headers={
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
        },
    )

    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            result = json.loads(resp.read())
            print(f"[ok] Review posted: id={result.get('id')}, comments={len(valid_comments)}")
    except urllib.error.HTTPError as e:
        error_body = e.read().decode()
        print(f"[error] GitHub API {e.code}: {error_body}")
        # 인라인 실패 시 일반 코멘트로 폴백
        post_plain_comment(pr_number, repo, token, body)


def post_plain_comment(pr_number: str, repo: str, token: str, body: str) -> None:
    """인라인 실패 시 일반 PR 코멘트로 폴백."""
    url = f"https://api.github.com/repos/{repo}/issues/{pr_number}/comments"
    payload = {"body": body}
    req = urllib.request.Request(
        url,
        data=json.dumps(payload).encode(),
        headers={
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json",
            "Accept": "application/vnd.github+json",
        },
    )
    with urllib.request.urlopen(req, timeout=30) as resp:
        print(f"[ok] Fallback comment posted: {resp.status}")


def main() -> None:
    pr_number = os.environ["PR_NUMBER"]
    repo = os.environ["GITHUB_REPOSITORY"]
    token = os.environ["GH_TOKEN"]
    api_key = os.environ["GEMINI_API_KEY"]

    with open("pr.diff", encoding="utf-8") as f:
        diff = f.read()

    if not diff.strip():
        print("[skip] Empty diff")
        sys.exit(0)

    changed_files = parse_diff(diff)
    print(f"[info] Changed files: {list(changed_files.keys())}")

    if not changed_files:
        print("[skip] No changed lines found")
        sys.exit(0)

    review_data = call_gemini(diff, changed_files, api_key)
    post_review(pr_number, repo, token, review_data, changed_files)


if __name__ == "__main__":
    main()
