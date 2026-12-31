import { describe, expect, it } from 'vitest';
import { announce, shouldAnnounce, type LiveText } from './announce.ts';
import { applyAbsent, applyStatus, initialState } from './waiting.ts';

it('처음 순번은 바로 읽는다', () => {
	expect(shouldAnnounce(null, 120, 0)).toBe(true);
});

it('30초가 지나기 전에는 순번이 바뀌어도 읽지 않는다', () => {
	expect(shouldAnnounce({ rank: 120, at: 0 }, 118, 2_000)).toBe(false);
	expect(shouldAnnounce({ rank: 120, at: 0 }, 90, 30_000)).toBe(true);
});

it('순번이 그대로면 시간이 지나도 되풀이하지 않는다', () => {
	expect(shouldAnnounce({ rank: 120, at: 0 }, 120, 600_000)).toBe(false);
});

it('바로 다음 차례가 되면 기다리지 않고 읽는다', () => {
	expect(shouldAnnounce({ rank: 3, at: 0 }, 0, 2_000)).toBe(true);
});

describe('화면이 바뀔 때', () => {
	const inLine = (rank: number) =>
		applyStatus(initialState(null), { status: 'WAITING', rank, totalWaiting: 500 });
	const admitted = applyStatus(inLine(17), { status: 'ELIGIBLE' });
	const silent: LiveText = { text: '', last: null };
	const read = announce(silent, inLine(17), 0);

	it('입장하면 지난 순번 대신 입장을 알린다', () => {
		expect(read.text).toBe('내 앞에 17명이 있어요.');
		expect(announce(read, admitted, 2_000).text).toBe('입장했어요.');
	});

	it('줄에서 빠지면 지난 순번을 지운다', () => {
		expect(announce(read, applyAbsent(inLine(17)), 2_000).text).toBe('');
	});

	it('입장한 뒤 다시 줄을 서면 새 순번을 바로 읽는다', () => {
		const again = announce(announce(read, admitted, 2_000), inLine(900), 4_000);
		expect(again.text).toBe('내 앞에 900명이 있어요.');
	});
});
