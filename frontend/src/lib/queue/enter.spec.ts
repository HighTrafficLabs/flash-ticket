import { describe, expect, it, vi } from 'vitest';
import type { ApiFailure, QueueStatus, Result } from '#lib/api/client.ts';
import { joinQueue } from './enter.ts';

const failed = (failure: ApiFailure) => ({ ok: false, failure }) as const;
const api = (status: number, code: string | null) => failed({ kind: 'api', status, code });
const noAnswer = failed({ kind: 'no-answer' });
const inLine = { ok: true, data: { status: 'WAITING', rank: 3, totalWaiting: 9 } } as const;

function setup(entered: Result<null>, ...statuses: Result<QueueStatus>[]) {
	const status = vi.fn(() => Promise.resolve(statuses.shift() ?? noAnswer));
	const wait = vi.fn(() => Promise.resolve());
	const enter = vi.fn(() => Promise.resolve(entered));
	return {
		enter,
		status,
		wait,
		run: () => joinQueue({ enter, status, wait, onChecking: () => {}, random: () => 0.5 })
	};
}

describe('joinQueue', () => {
	it.each([
		[{ ok: true, data: null } as const, 'in-line'],
		[api(409, 'ALREADY_IN_QUEUE'), 'in-line'],
		[api(409, 'EVENT_NOT_ON_SALE'), 'not-on-sale'],
		[api(404, 'NOT_FOUND'), 'not-found'],
		[api(400, 'INVALID_REQUEST'), 'not-in-line']
	])('서버가 분명히 답하면 상태를 묻지 않는다: %o', async (entered, outcome) => {
		const { run, status } = setup(entered);
		expect(await run()).toBe(outcome);
		expect(status).not.toHaveBeenCalled();
	});

	it.each([[api(503, 'QUEUE_UNAVAILABLE')], [api(502, null)], [noAnswer]])(
		'처리됐는지 모르면 다시 서지 않고 상태를 확인한다: %o',
		async (entered) => {
			const { run, enter } = setup(entered, inLine);
			expect(await run()).toBe('in-line');
			expect(enter).toHaveBeenCalledTimes(1);
		}
	);

	it('줄에 없는 것이 확인돼야 다시 시도할 수 있다', async () => {
		const { run } = setup(noAnswer, api(503, 'QUEUE_UNAVAILABLE'), api(404, 'NOT_IN_QUEUE'));
		expect(await run()).toBe('not-in-line');
	});

	it('끝내 확인하지 못하면 모른다고 답한다', async () => {
		const { run, status, wait } = setup(noAnswer);
		expect(await run()).toBe('unknown');
		expect(status).toHaveBeenCalledTimes(3);
		expect(wait).toHaveBeenCalledTimes(2);
	});
});
