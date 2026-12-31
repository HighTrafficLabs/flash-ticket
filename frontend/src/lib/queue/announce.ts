const INTERVAL_MS = 30_000;

export interface Announcement {
	rank: number;
	at: number;
}

/**
 * 스크린 리더에 순번을 읽어 줄 때인지. 순번은 2초마다 바뀔 수 있어 그대로 읽으면 다른 내용을 들을 수 없다.
 * 처음 한 번, 그 뒤로는 30초에 한 번, 바로 다음 차례가 되면 곧바로 알린다.
 */
export function shouldAnnounce(last: Announcement | null, rank: number, now: number): boolean {
	if (last === null) return true;
	if (rank === last.rank) return false;
	return rank === 0 || now - last.at >= INTERVAL_MS;
}
