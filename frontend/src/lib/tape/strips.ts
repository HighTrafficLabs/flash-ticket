/** 손으로 뜯어 붙인 테이프 조각의 모양. 같은 seed는 같은 모양이라 다시 그려도 흔들리지 않는다. */

export interface Strip {
	x: number;
	y: number;
	angle: number;
	points: string;
}

type Line = readonly [x1: number, y1: number, x2: number, y2: number];

export const DIGIT_WIDTH = 100;
export const DIGIT_HEIGHT = 160;
const STRIP_WIDTH = 25;

const TOP: Line = [3, 13, 97, 12];
const BOTTOM: Line = [3, 147, 97, 148];
const LEFT: Line = [14, 3, 13, 157];
const RIGHT: Line = [87, 3, 86, 157];
const MIDDLE: Line = [6, 80, 95, 79];

const DIGITS: Record<string, readonly Line[]> = {
	'0': [LEFT, TOP, RIGHT, BOTTOM],
	'1': [
		[14, 44, 58, 9],
		[54, 3, 53, 157],
		[10, 147, 97, 148]
	],
	'2': [TOP, [87, 3, 86, 84], [92, 70, 12, 140], BOTTOM],
	'3': [TOP, RIGHT, [30, 80, 95, 79], BOTTOM],
	'4': [
		[62, 3, 10, 112],
		[2, 108, 98, 107],
		[73, 48, 72, 157]
	],
	'5': [TOP, [14, 3, 13, 86], [3, 77, 96, 76], [87, 66, 86, 157], BOTTOM],
	'6': [LEFT, [3, 13, 92, 12], [6, 77, 96, 76], [87, 66, 86, 157], BOTTOM],
	'7': [
		[3, 13, 97, 12],
		[88, 6, 38, 157]
	],
	'8': [LEFT, TOP, RIGHT, MIDDLE, BOTTOM],
	'9': [[14, 3, 13, 94], TOP, [4, 84, 95, 83], RIGHT, [8, 147, 97, 148]]
};
const COMMA: Line = [20, 138, 8, 176];
const CROSS: readonly Line[] = [
	[8, 10, 92, 90],
	[91, 8, 9, 92]
];
const DOOR: readonly Line[] = [
	[10, 160, 11, 2],
	[2, 12, 98, 11],
	[90, 2, 89, 160]
];

export const digitStrips = (digit: string, seed: number) => layStrips(DIGITS[digit] ?? [], seed);
export const commaStrips = () => layStrips([COMMA], 7, 20);
export const crossStrips = () => layStrips(CROSS, 3, 24);
export const doorStrips = () => layStrips(DOOR, 5, 18);

function layStrips(lines: readonly Line[], seed: number, width = STRIP_WIDTH): Strip[] {
	const random = createRandom(seed);
	const nudge = () => (random() - 0.5) * 5;
	return lines.map(([x1, y1, x2, y2]) => {
		const [x, y] = [x1 + nudge() / 2, y1 + nudge() / 2];
		const [dx, dy] = [x2 + nudge() - x, y2 + nudge() - y];
		return {
			x,
			y,
			angle: (Math.atan2(dy, dx) * 180) / Math.PI,
			points: tornOutline(Math.hypot(dx, dy), width, random)
		};
	});
}

/** 길이 방향은 곧고 양 끝만 뜯긴 외곽선. 원점은 시작 변의 가운데다. */
function tornOutline(length: number, width: number, random: () => number): string {
	const teeth = [0, 0.18, 0.4, 0.55, 0.8, 1];
	const tear = () => random() * 5;
	const start = teeth.map((t) => [tear(), (t - 0.5) * width]);
	const end = teeth.map((t) => [length - tear(), (0.5 - t) * width]);
	return [...start, ...end].map((point) => point.map((n) => n.toFixed(1)).join()).join(' ');
}

/** mulberry32 */
function createRandom(seed: number): () => number {
	let state = seed;
	return () => {
		state = (state + 0x6d2b79f5) | 0;
		let t = Math.imul(state ^ (state >>> 15), 1 | state);
		t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
		return ((t ^ (t >>> 14)) >>> 0) / 2 ** 32;
	};
}
