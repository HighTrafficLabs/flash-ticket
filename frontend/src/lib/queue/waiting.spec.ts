import { describe, expect, it } from 'vitest';
import type { QueueStatus } from '#lib/api/client.ts';
import {
	applyAbsent,
	applyStatus,
	initialState,
	progress,
	toRecord,
	withLink,
	type WaitingState
} from './waiting.ts';

const waiting = (rank: number, totalWaiting = 500): QueueStatus => ({
	status: 'WAITING',
	rank,
	totalWaiting
});
const eligible: QueueStatus = { status: 'ELIGIBLE' };

function after(state: WaitingState, ...statuses: QueueStatus[]): WaitingState {
	return statuses.reduce(applyStatus, state);
}

describe('순번', () => {
	it('늦게 도착한 메시지가 순번을 되돌리지 않는다', () => {
		const state = after(initialState(null), waiting(100, 500), waiting(80, 480), waiting(90, 495));
		expect(state).toMatchObject({ position: { rank: 80, totalWaiting: 480 }, startRank: 100 });
	});

	it('순번이 같으면 전체 대기 인원은 새로 반영한다', () => {
		const state = after(initialState(null), waiting(80, 480), waiting(80, 620));
		expect(state).toMatchObject({ position: { rank: 80, totalWaiting: 620 } });
	});

	it('새로고침하면 저장된 순번에서 이어 가고 출발점을 지킨다', () => {
		const record = { startRank: 100, lastRank: 60, totalWaiting: 400 };
		expect(initialState(record)).toMatchObject({ position: { rank: 60 }, confirmed: false });
		expect(after(initialState(record), waiting(55))).toMatchObject({
			position: { rank: 55 },
			startRank: 100
		});
	});

	it('저장된 기록보다 순번이 크면 예전 줄의 기록으로 보고 새로 시작한다', () => {
		const stale = initialState({ startRank: 100, lastRank: 5, totalWaiting: 400 });
		expect(after(stale, waiting(900))).toMatchObject({ position: { rank: 900 }, startRank: 900 });
	});
});

describe('입장과 이탈', () => {
	it('입장한 뒤에 도착한 대기 메시지는 무시한다', () => {
		expect(after(initialState(null), waiting(1), eligible, waiting(1))).toEqual({
			phase: 'admitted'
		});
	});

	it('입장했다가 사라진 것과 기다리다 사라진 것을 구분한다', () => {
		expect(applyAbsent(after(initialState(null), eligible))).toEqual({
			phase: 'absent',
			wasAdmitted: true
		});
		expect(applyAbsent(initialState(null))).toEqual({ phase: 'absent', wasAdmitted: false });
	});

	it('줄에 없다고 확인된 뒤에는 늦은 메시지로 되살아나지 않는다', () => {
		expect(applyStatus(applyAbsent(initialState(null)), waiting(3)).phase).toBe('absent');
	});
});

it('연결이 끊겨도 마지막 순번은 남는다', () => {
	const state = withLink(after(initialState(null), waiting(42)), 'reconnecting');
	expect(state).toMatchObject({ link: 'reconnecting', position: { rank: 42 } });
});

it('진행 비율은 줄을 선 자리에서 0, 바로 다음 차례에 1이다', () => {
	expect(progress(100, 100)).toBe(0);
	expect(progress(100, 50)).toBe(0.5);
	expect(progress(100, 0)).toBe(1);
	expect(progress(0, 0)).toBe(1);
});

it('기다리는 동안에만 기록을 남긴다', () => {
	expect(toRecord(initialState(null))).toBeNull();
	expect(toRecord(after(initialState(null), waiting(9, 30)))).toEqual({
		startRank: 9,
		lastRank: 9,
		totalWaiting: 30
	});
	expect(toRecord(after(initialState(null), eligible))).toBeNull();
});
