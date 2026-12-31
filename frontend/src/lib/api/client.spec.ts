import { afterEach, describe, expect, it, vi } from 'vitest';
import { enterQueue, getEvent, getQueueStatus, isId, isOutage, listEvents } from './client.ts';

const BIG_ID = '805312345678901249';
const event = {
	id: BIG_ID,
	title: '공연',
	description: null,
	startAt: '2027-03-01T10:00:00Z',
	endAt: '2027-03-01T12:00:00Z',
	status: 'PUBLISHED'
};

function respond(status: number, body: string) {
	const mock = vi.fn((url: string, init?: RequestInit) => {
		void [url, init];
		return Promise.resolve(new Response(body, { status }));
	});
	vi.stubGlobal('fetch', mock);
	return mock;
}

afterEach(() => vi.unstubAllGlobals());

describe('ID', () => {
	it('2^53을 넘는 ID를 그대로 보내고 받는다', async () => {
		const fetch = respond(200, JSON.stringify(event));
		expect(await getEvent(BIG_ID)).toMatchObject({ ok: true, data: { id: BIG_ID } });
		expect(fetch.mock.calls[0][0]).toBe(`/api/v1/events/${BIG_ID}`);

		const enter = respond(201, '{}');
		await enterQueue(BIG_ID, '9007199254740991');
		expect(enter.mock.calls[0][1]?.body).toBe(
			`{"eventId":"${BIG_ID}","userId":"9007199254740991"}`
		);
	});

	it.each(['abc', '0', '-1', '1/../2', '9223372036854775808', '99999999999999999999'])(
		'ID가 될 수 없는 %s는 서버에 묻지 않고 없는 것으로 본다',
		async (id) => {
			const fetch = respond(200, '{}');
			expect(isId(id)).toBe(false);
			expect(await getEvent(id)).toMatchObject({ ok: false, failure: { status: 404 } });
			expect(fetch).not.toHaveBeenCalled();
		}
	);

	it('Long의 최댓값은 받는다', () => {
		expect(isId('9223372036854775807')).toBe(true);
	});
});

describe('실패', () => {
	it('오류 코드를 읽는다', async () => {
		respond(404, '{"code":"NOT_IN_QUEUE","message":"x","timestamp":"t"}');
		expect(await getQueueStatus('1', '2')).toEqual({
			ok: false,
			failure: { kind: 'api', status: 404, code: 'NOT_IN_QUEUE' }
		});
	});

	it('프록시가 HTML로 답한 5xx는 장애로 본다', async () => {
		respond(502, '<html>Bad Gateway</html>');
		const result = await getQueueStatus('1', '2');
		expect(result).toEqual({ ok: false, failure: { kind: 'api', status: 502, code: null } });
		expect(!result.ok && isOutage(result.failure)).toBe(true);
	});

	it('연결 실패와 알아볼 수 없는 200은 답을 못 받은 것으로 본다', async () => {
		vi.stubGlobal('fetch', () => Promise.reject(new TypeError('failed')));
		expect(await getQueueStatus('1', '2')).toMatchObject({ failure: { kind: 'no-answer' } });
		respond(200, '{"status":"WAITING","rank":null,"totalWaiting":3}');
		expect(await getQueueStatus('1', '2')).toMatchObject({ failure: { kind: 'no-answer' } });
	});

	it('4xx는 장애가 아니다', () => {
		expect(isOutage({ kind: 'api', status: 409, code: 'ALREADY_IN_QUEUE' })).toBe(false);
	});
});

it('목록에서 읽을 수 없는 항목은 빼고 나머지를 보여 준다', async () => {
	respond(200, JSON.stringify({ content: [event, { id: 3 }], totalElements: 2, last: true }));
	expect(await listEvents(0)).toMatchObject({
		ok: true,
		data: { events: [{ id: BIG_ID }], total: 2, last: true }
	});
});
