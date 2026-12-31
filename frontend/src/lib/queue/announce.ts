import { formatCount } from '#lib/format.ts';
import type { WaitingState } from './waiting.ts';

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

/** 스크린 리더용 영역에 넣을 문장과 마지막으로 읽은 순번. */
export interface LiveText {
	text: string;
	last: Announcement | null;
}

/** 화면이 바뀌면 지난 순번을 남기지 않는다. 줄에 없다는 것은 초점을 받는 제목이 알린다. */
export function announce(live: LiveText, state: WaitingState, now: number): LiveText {
	if (state.phase === 'admitted') return { text: '입장했어요.', last: null };
	if (state.phase === 'absent') return { text: '', last: null };
	if (!state.confirmed || state.position === null) return live;

	const { rank } = state.position;
	if (!shouldAnnounce(live.last, rank, now)) return live;
	return {
		text: rank === 0 ? '바로 다음 차례예요.' : `내 앞에 ${formatCount(rank)}명이 있어요.`,
		last: { rank, at: now }
	};
}
