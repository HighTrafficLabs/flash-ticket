import type { QueueStatus } from '#lib/api/client.ts';
import type { QueueRecord } from './record.ts';

export interface Position {
	rank: number;
	totalWaiting: number;
}

export type WaitingState =
	| {
			phase: 'waiting';
			position: Position | null;
			startRank: number | null;
			/** 이번 화면에서 서버가 순번을 확인해 줬는지. 아니면 position은 지난 기록이다. */
			confirmed: boolean;
			link: 'connecting' | 'live' | 'reconnecting';
	  }
	| { phase: 'admitted' }
	/** 서버가 줄에 없다고 답했다. */
	| { phase: 'absent'; wasAdmitted: boolean };

export function initialState(record: QueueRecord | null): WaitingState {
	return {
		phase: 'waiting',
		position: record && { rank: record.lastRank, totalWaiting: record.totalWaiting },
		startRank: record?.startRank ?? null,
		confirmed: false,
		link: 'connecting'
	};
}

/**
 * 서버가 알려 준 상태를 반영한다.
 *
 * 한 번 선 줄에서 순번은 줄기만 한다. 그래서 확인된 순번보다 큰 값은 늦게 도착한 메시지로 보고 버린다. 다만 저장된 기록과
 * 처음 맞춰 볼 때는 서버가 옳다. 값이 더 크면 기록이 예전에 섰던 줄의 것이다. 새 연결의 첫 값은 `applyFirstStatus`로
 * 반영한다.
 */
export function applyStatus(state: WaitingState, status: QueueStatus): WaitingState {
	if (state.phase !== 'waiting') return state;
	if (status.status === 'ELIGIBLE') return { phase: 'admitted' };

	const { rank, totalWaiting } = status;
	const wentBack = state.position !== null && rank > state.position.rank;
	if (wentBack && state.confirmed) return state;

	return {
		...state,
		position: { rank, totalWaiting },
		startRank: wentBack ? rank : (state.startRank ?? rank),
		confirmed: true
	};
}

/** 끊긴 사이에 다른 탭에서 나갔다가 다시 섰을 수 있다. 새로 연결해 처음 받은 순번은 더 커도 믿고 새로 시작한다. */
export function applyFirstStatus(state: WaitingState, status: QueueStatus): WaitingState {
	return applyStatus(state.phase === 'waiting' ? { ...state, confirmed: false } : state, status);
}

export function applyAbsent(state: WaitingState): WaitingState {
	return state.phase === 'absent'
		? state
		: { phase: 'absent', wasAdmitted: state.phase === 'admitted' };
}

export function withLink(state: WaitingState, link: 'live' | 'reconnecting'): WaitingState {
	return state.phase === 'waiting' && state.link !== link ? { ...state, link } : state;
}

/** 줄을 선 자리(0)에서 입구 바로 앞(1)까지 온 비율. 처음부터 맨 앞이었어도 바로 다음 차례면 1이다. */
export function progress(startRank: number, rank: number): number {
	return rank === 0 ? 1 : (startRank - rank) / startRank;
}

export function toRecord(state: WaitingState): QueueRecord | null {
	if (state.phase !== 'waiting' || state.position === null || state.startRank === null) return null;
	return {
		startRank: state.startRank,
		lastRank: state.position.rank,
		totalWaiting: state.position.totalWaiting
	};
}
