const FLOOR_MS = 500;
const FIRST_CEILING_MS = 4_000;
const MAX_CEILING_MS = 30_000;
const ROLLOVER_SPREAD_MS = 3_000;

/**
 * 연속 실패 횟수에 따른 재시도 간격. 상한만 두 배씩 늘리고 그 안에서 고르게 뽑는다(full jitter).
 * 서버가 재시작하면 수천 명이 같은 순간에 끊기므로, 첫 재시도부터 흩어져야 한다.
 */
export function retryDelay(failures: number, random: () => number): number {
	const ceiling = Math.min(MAX_CEILING_MS, FIRST_CEILING_MS * 2 ** Math.max(0, failures - 1));
	return FLOOR_MS + random() * (ceiling - FLOOR_MS);
}

/** 서버가 정해진 시간이 지나 스트림을 정상적으로 닫았을 때의 간격. 같이 들어온 사람은 같이 끊긴다. */
export function rolloverDelay(random: () => number): number {
	return random() * ROLLOVER_SPREAD_MS;
}
