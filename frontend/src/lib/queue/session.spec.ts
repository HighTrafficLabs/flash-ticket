import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { QueueStatus, Result } from '#lib/api/client.ts';
import { WaitingSession, type StreamHandlers } from './session.ts';
import { initialState, type WaitingState } from './waiting.ts';

const waiting = (rank: number): QueueStatus => ({ status: 'WAITING', rank, totalWaiting: 500 });
const outage: Result<QueueStatus> = {
	ok: false,
	failure: { kind: 'api', status: 503, code: 'QUEUE_UNAVAILABLE' }
};
const notInQueue: Result<QueueStatus> = {
	ok: false,
	failure: { kind: 'api', status: 404, code: 'NOT_IN_QUEUE' }
};

function setup(initial: WaitingState = initialState(null)) {
	const streams: (StreamHandlers & { closed: boolean })[] = [];
	const fetchStatus = vi.fn(() => Promise.resolve<Result<QueueStatus>>(outage));
	const requestLeave = vi.fn(() => Promise.resolve<Result<null>>({ ok: true, data: null }));
	const seen: WaitingState[] = [];
	const session = new WaitingSession({
		initial,
		openStream: (handlers) => {
			const stream = { ...handlers, closed: false };
			streams.push(stream);
			return { close: () => (stream.closed = true) };
		},
		fetchStatus,
		requestLeave,
		onUpdate: (state) => seen.push(state),
		random: () => 0.5
	});
	session.start();
	return {
		session,
		streams,
		fetchStatus,
		requestLeave,
		latestStream: () => streams[streams.length - 1],
		state: () => seen[seen.length - 1]
	};
}

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

describe('정상 종료', () => {
	it('5분 뒤 서버가 닫으면 재연결을 알리지 않고 이어 간다', async () => {
		const { streams, latestStream, state, fetchStatus } = setup();
		for (let t = 0; t < 300; t += 2) {
			latestStream().onStatus(waiting(400 - t));
			await vi.advanceTimersByTimeAsync(2_000);
		}
		latestStream().onDisconnect();
		expect(state()).toMatchObject({ link: 'live' });

		await vi.advanceTimersByTimeAsync(1_500);
		expect(streams).toHaveLength(2);
		expect(fetchStatus).not.toHaveBeenCalled();
		latestStream().onStatus(waiting(90));
		await vi.advanceTimersByTimeAsync(6_000);
		expect(state()).toMatchObject({ link: 'live', position: { rank: 90 } });
	});

	it('새 연결이 바로 이어지지 않으면 그때 알린다', async () => {
		const { latestStream, state } = setup();
		for (let t = 0; t < 40; t += 2) {
			latestStream().onStatus(waiting(10));
			await vi.advanceTimersByTimeAsync(2_000);
		}
		latestStream().onDisconnect();
		await vi.advanceTimersByTimeAsync(5_000);
		expect(state()).toMatchObject({ link: 'reconnecting', position: { rank: 10 } });
	});
});

describe('장애', () => {
	it('연결이 실패하면 순번을 지킨 채 상태를 먼저 묻고 다시 연결한다', async () => {
		const { streams, latestStream, state, fetchStatus } = setup();
		latestStream().onStatus(waiting(42));
		latestStream().onDisconnect();
		expect(streams[0].closed).toBe(true);
		expect(state()).toMatchObject({ link: 'reconnecting', position: { rank: 42 } });

		fetchStatus.mockResolvedValueOnce({ ok: true, data: waiting(40) });
		await vi.advanceTimersByTimeAsync(2_250);
		expect(streams).toHaveLength(2);
		expect(state()).toMatchObject({ link: 'reconnecting', position: { rank: 40 } });

		latestStream().onStatus(waiting(39));
		expect(state()).toMatchObject({ link: 'live', position: { rank: 39 } });
	});

	it('장애가 이어지면 간격을 늘리고 스트림은 열지 않는다', async () => {
		const { streams, latestStream, fetchStatus } = setup();
		latestStream().onDisconnect();
		await vi.advanceTimersByTimeAsync(2_250);
		expect(fetchStatus).toHaveBeenCalledTimes(1);
		await vi.advanceTimersByTimeAsync(4_000);
		expect(fetchStatus).toHaveBeenCalledTimes(1);
		await vi.advanceTimersByTimeAsync(250);
		expect(fetchStatus).toHaveBeenCalledTimes(2);
		expect(streams).toHaveLength(1);
	});

	it('붙자마자 끊기는 연결이 되풀이되면 간격이 계속 늘어난다', async () => {
		const { streams, latestStream, fetchStatus } = setup();
		fetchStatus.mockResolvedValue({ ok: true, data: waiting(7) });
		for (const delay of [2_250, 4_250, 8_250]) {
			latestStream().onStatus(waiting(7));
			latestStream().onDisconnect();
			const opened = streams.length;
			await vi.advanceTimersByTimeAsync(delay - 1);
			expect(streams).toHaveLength(opened);
			await vi.advanceTimersByTimeAsync(1);
			expect(streams).toHaveLength(opened + 1);
		}
	});

	it('한동안 잘 이어진 연결이 끊기면 간격을 처음부터 다시 센다', async () => {
		const { streams, latestStream, fetchStatus } = setup();
		fetchStatus.mockResolvedValue({ ok: true, data: waiting(7) });
		for (let round = 1; round <= 3; round++) {
			for (let t = 0; t < 60; t += 2) {
				latestStream().onStatus(waiting(7));
				await vi.advanceTimersByTimeAsync(2_000);
			}
			await vi.advanceTimersByTimeAsync(10_000);
			expect(streams[round - 1].closed).toBe(true);
			await vi.advanceTimersByTimeAsync(2_249);
			expect(streams).toHaveLength(round);
			await vi.advanceTimersByTimeAsync(1);
			expect(streams).toHaveLength(round + 1);
		}
	});

	it('다시 연결하면 처음 받은 순번은 더 커도 믿고, 그 뒤로는 되돌리지 않는다', async () => {
		const { latestStream, state, fetchStatus } = setup();
		latestStream().onStatus(waiting(50));
		latestStream().onDisconnect();
		fetchStatus.mockResolvedValueOnce({ ok: true, data: waiting(900) });
		await vi.advanceTimersByTimeAsync(2_250);
		expect(state()).toMatchObject({ link: 'reconnecting', position: { rank: 900 } });

		latestStream().onStatus(waiting(901));
		expect(state()).toMatchObject({ link: 'live', position: { rank: 901 }, startRank: 901 });
		latestStream().onStatus(waiting(880));
		latestStream().onStatus(waiting(890));
		expect(state()).toMatchObject({ link: 'live', position: { rank: 880 }, startRank: 901 });
	});

	it('서버가 9초쯤 조용한 것은 참고, 12초가 지나면 끊긴 연결로 본다', async () => {
		const { streams, latestStream, state } = setup();
		latestStream().onStatus(waiting(42));
		await vi.advanceTimersByTimeAsync(11_000);
		expect(state()).toMatchObject({ link: 'live' });
		await vi.advanceTimersByTimeAsync(1_000);
		expect(streams[0].closed).toBe(true);
		expect(state()).toMatchObject({ link: 'reconnecting' });
	});

	it('queue-error의 저장소 장애는 재시도하고, 줄에 없다는 답은 끝낸다', async () => {
		const { streams, latestStream, state, fetchStatus } = setup();
		latestStream().onQueueError('QUEUE_UNAVAILABLE');
		expect(state()).toMatchObject({ phase: 'waiting', link: 'reconnecting' });
		fetchStatus.mockResolvedValueOnce({ ok: true, data: waiting(3) });
		await vi.advanceTimersByTimeAsync(2_250);

		latestStream().onQueueError('NOT_IN_QUEUE');
		expect(state()).toEqual({ phase: 'absent', wasAdmitted: false });
		await vi.advanceTimersByTimeAsync(120_000);
		expect(streams).toHaveLength(2);
	});

	it('재연결 중에 줄에서 빠진 것을 알게 되면 멈춘다', async () => {
		const { latestStream, state, fetchStatus } = setup();
		fetchStatus.mockResolvedValue(notInQueue);
		latestStream().onDisconnect();
		await vi.advanceTimersByTimeAsync(120_000);
		expect(state()).toMatchObject({ phase: 'absent' });
		expect(fetchStatus).toHaveBeenCalledTimes(1);
	});
});

describe('입장', () => {
	it('입장하면 스트림을 닫고, 자격이 사라지면 알린다', async () => {
		const { streams, latestStream, state, fetchStatus } = setup();
		latestStream().onStatus({ status: 'ELIGIBLE' });
		expect(state()).toEqual({ phase: 'admitted' });
		expect(streams[0].closed).toBe(true);

		fetchStatus.mockResolvedValueOnce({ ok: true, data: { status: 'ELIGIBLE' } });
		await vi.advanceTimersByTimeAsync(30_000);
		await vi.advanceTimersByTimeAsync(30_000);
		expect(state()).toEqual({ phase: 'admitted' });

		fetchStatus.mockResolvedValue(notInQueue);
		await vi.advanceTimersByTimeAsync(30_000);
		expect(state()).toEqual({ phase: 'absent', wasAdmitted: true });
		expect(streams).toHaveLength(1);
	});
});

describe('입장한 뒤 다른 탭에서 다시 줄을 섰을 때', () => {
	it('새 순번으로 대기를 다시 시작한다', async () => {
		const { streams, latestStream, state, fetchStatus } = setup();
		latestStream().onStatus(waiting(3));
		latestStream().onStatus({ status: 'ELIGIBLE' });
		fetchStatus.mockResolvedValue({ ok: true, data: waiting(900) });
		await vi.advanceTimersByTimeAsync(30_000);
		expect(state()).toEqual({
			phase: 'waiting',
			position: { rank: 900, totalWaiting: 500 },
			startRank: 900,
			confirmed: true,
			link: 'connecting'
		});
		expect(streams).toHaveLength(2);

		latestStream().onStatus(waiting(899));
		expect(state()).toMatchObject({ link: 'live', position: { rank: 899 }, startRank: 900 });
	});
});

describe('나가기', () => {
	const failed: Result<null> = { ok: false, failure: { kind: 'no-answer' } };

	it('나가는 동안 스트림을 닫고, 나가지 못하면 다시 잇는다', async () => {
		const { session, streams, requestLeave } = setup();
		requestLeave.mockResolvedValueOnce(failed);
		const leaving = session.leave();
		expect(streams[0].closed).toBe(true);
		expect(await leaving).toEqual({ left: false, stopped: false });
		expect(streams).toHaveLength(2);

		expect(await session.leave()).toEqual({ left: true, stopped: false });
		expect(streams).toHaveLength(2);
	});

	it('답을 기다리는 사이 화면이 사라졌으면 실패해도 다시 잇지 않는다', async () => {
		const { session, streams, requestLeave } = setup();
		requestLeave.mockResolvedValueOnce(failed);
		const leaving = session.leave();
		session.stop();
		await vi.advanceTimersByTimeAsync(120_000);
		expect(streams).toHaveLength(1);
		expect(await leaving).toEqual({ left: false, stopped: true });
	});

	it('답을 기다리는 사이 화면이 사라졌으면 나간 뒤에 멈췄다고 알린다', async () => {
		const { session } = setup();
		const leaving = session.leave();
		session.stop();
		expect(await leaving).toEqual({ left: true, stopped: true });
	});
});

describe('제어', () => {
	it('기다리는 중에만 즉시 재시도하고, 겹쳐 눌러도 한 번만 묻는다', async () => {
		const { session, latestStream, fetchStatus } = setup();
		session.retryNow();
		expect(fetchStatus).not.toHaveBeenCalled();
		latestStream().onDisconnect();
		session.retryNow();
		session.retryNow();
		expect(fetchStatus).toHaveBeenCalledTimes(1);
		await vi.advanceTimersByTimeAsync(0);
	});

	it('멈춘 뒤에 도착한 응답과 예약은 버린다', async () => {
		const { session, streams, latestStream, fetchStatus, state } = setup();
		latestStream().onDisconnect();
		fetchStatus.mockResolvedValue({ ok: true, data: waiting(1) });
		session.retryNow();
		session.stop();
		await vi.advanceTimersByTimeAsync(120_000);
		expect(streams).toHaveLength(1);
		expect(state()).toMatchObject({ position: null });
	});
});
