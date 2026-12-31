import { expect, it } from 'vitest';
import { shouldAnnounce } from './announce.ts';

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
