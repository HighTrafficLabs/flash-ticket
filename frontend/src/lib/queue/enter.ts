import {
	hasCode,
	isOutage,
	type ApiFailure,
	type QueueStatus,
	type Result
} from '#lib/api/client.ts';
import { retryDelay } from './backoff.ts';

/**
 * - `in-line`: 줄에 섰거나 이미 서 있다. 대기 화면으로 가면 된다.
 * - `not-in-line`: 서지 못한 것이 확인됐다. 다시 시도해도 된다.
 * - `unknown`: 섰는지 확인하지 못했다. 다시 서기 전에 확인부터 해야 한다.
 */
export type JoinOutcome = 'in-line' | 'not-in-line' | 'unknown' | 'not-on-sale' | 'not-found';

export interface JoinApi {
	enter(): Promise<Result<null>>;
	status(): Promise<Result<QueueStatus>>;
	/** 처리 여부를 몰라 `/status`로 확인하기 시작할 때 부른다. */
	onChecking(): void;
	wait(ms: number): Promise<void>;
	random(): number;
}

const CHECKS = 3;

export async function joinQueue(api: JoinApi): Promise<JoinOutcome> {
	const result = await api.enter();
	return result.ok ? 'in-line' : afterFailure(result.failure, api);
}

async function afterFailure(failure: ApiFailure, api: JoinApi): Promise<JoinOutcome> {
	if (hasCode(failure, 'ALREADY_IN_QUEUE')) return 'in-line';
	if (hasCode(failure, 'EVENT_NOT_ON_SALE')) return 'not-on-sale';
	if (hasCode(failure, 'NOT_FOUND')) return 'not-found';
	return isOutage(failure) ? checkInLine(api) : 'not-in-line';
}

export async function checkInLine(api: Omit<JoinApi, 'enter'>): Promise<JoinOutcome> {
	api.onChecking();
	for (let attempt = 1; attempt <= CHECKS; attempt++) {
		const result = await api.status();
		if (result.ok) return 'in-line';
		if (!isOutage(result.failure)) return 'not-in-line';
		if (attempt < CHECKS) await api.wait(retryDelay(attempt, api.random));
	}
	return 'unknown';
}
