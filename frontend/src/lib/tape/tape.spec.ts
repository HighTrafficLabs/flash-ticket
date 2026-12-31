import { expect, it } from 'vitest';
import { TAPE_COLORS, tapeColor } from './color.ts';
import { digitStrips } from './strips.ts';

it('연속으로 발급된 ID도 다섯 색에 두루 퍼진다', () => {
	const base = 805312345678901248n;
	const counts = new Map<string, number>();
	for (let i = 0n; i < 500n; i++) {
		const color = tapeColor((base + (i << 22n)).toString());
		counts.set(color, (counts.get(color) ?? 0) + 1);
	}
	expect(counts.size).toBe(TAPE_COLORS.length);
	expect(Math.max(...counts.values())).toBeLessThan(200);
});

it('모든 숫자를 그리고, 같은 자리의 같은 숫자는 모양이 같다', () => {
	for (const digit of '0123456789') {
		expect(digitStrips(digit, 2).length).toBeGreaterThan(1);
		expect(digitStrips(digit, 2)).toEqual(digitStrips(digit, 2));
	}
});
