import { expect, it } from 'vitest';
import { formatEnd, formatStart } from './format.ts';

it('보는 곳과 상관없이 한국 시각으로 쓴다', () => {
	expect(formatStart('2027-02-28T15:30:00Z')).toBe('2027년 3월 1일 (월) 오전 12:30');
});

it('끝나는 날이 다르면 날짜도 쓴다', () => {
	const startAt = '2027-03-01T19:00:00+09:00';
	expect(formatEnd(startAt, '2027-03-01T21:00:00+09:00')).toBe('오후 9:00');
	expect(formatEnd(startAt, '2027-03-02T01:00:00+09:00')).toBe('3월 2일 (화) 오전 1:00');
});
