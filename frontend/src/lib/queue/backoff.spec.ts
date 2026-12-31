import { describe, expect, it } from 'vitest';
import { retryDelay, rolloverDelay } from './backoff.ts';

const lowest = () => 0;
const highest = () => 0.999_999;

describe('retryDelay', () => {
	it('실패가 이어지면 상한이 두 배씩 늘고 30초에서 멈춘다', () => {
		const ceilings = [1, 2, 3, 4, 5, 50].map((n) => Math.round(retryDelay(n, highest) / 1000));
		expect(ceilings).toEqual([4, 8, 16, 30, 30, 30]);
	});

	it('아무리 빨라도 0.5초는 쉰다', () => {
		expect(retryDelay(1, lowest)).toBe(500);
		expect(retryDelay(10, lowest)).toBe(500);
	});

	it('같은 순간에 끊긴 클라이언트가 고르게 흩어진다', () => {
		const perSecond = new Array<number>(4).fill(0);
		for (let i = 0; i < 4000; i++) perSecond[Math.floor(retryDelay(1, Math.random) / 1000)]++;
		expect(Math.max(...perSecond)).toBeLessThan(1500);
	});
});

it('정상 종료 뒤에는 3초 안에서 흩어져 다시 연결한다', () => {
	expect(rolloverDelay(lowest)).toBe(0);
	expect(rolloverDelay(highest)).toBeLessThan(3000);
});
