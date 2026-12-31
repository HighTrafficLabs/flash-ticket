/** 새로고침해도 마지막 순번과 진행 정도를 바로 보여 주기 위해 이벤트별로 남기는 기록. */

export interface QueueRecord {
	/** 줄을 섰을 때의 순번 */
	startRank: number;
	/** 마지막으로 확인한 순번 */
	lastRank: number;
	totalWaiting: number;
}

const key = (eventId: string) => `flash-ticket:queue:${eventId}`;

export function readRecord(
	eventId: string,
	storage: () => Storage = () => localStorage
): QueueRecord | null {
	try {
		const saved: unknown = JSON.parse(storage().getItem(key(eventId)) ?? 'null');
		return isQueueRecord(saved) ? saved : null;
	} catch {
		return null;
	}
}

/** 기록은 편의일 뿐이라 저장에 실패해도 대기는 계속된다. */
export function writeRecord(
	eventId: string,
	record: QueueRecord | null,
	storage: () => Storage = () => localStorage
): void {
	try {
		if (record === null) storage().removeItem(key(eventId));
		else storage().setItem(key(eventId), JSON.stringify(record));
	} catch {
		// 저장소를 쓸 수 없는 브라우저
	}
}

function isQueueRecord(value: unknown): value is QueueRecord {
	if (typeof value !== 'object' || value === null) return false;
	const { startRank, lastRank, totalWaiting } = value as Record<string, unknown>;
	return (
		[startRank, lastRank, totalWaiting].every((n) => Number.isSafeInteger(n) && Number(n) >= 0) &&
		Number(startRank) >= Number(lastRank)
	);
}
