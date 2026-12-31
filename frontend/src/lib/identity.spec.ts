import { describe, expect, it } from 'vitest';
import { createUserId, getUserId, isUserId, type RandomFill } from './identity.ts';

function memoryStorage(initial: Record<string, string> = {}): Storage {
	const items = new Map(Object.entries(initial));
	return {
		getItem: (key: string) => items.get(key) ?? null,
		setItem: (key: string, value: string) => void items.set(key, value)
	} as Storage;
}

const fillWith =
	(...draws: [number, number][]): RandomFill =>
	(words) =>
		words.set(draws.shift() ?? [0, 1]);

describe('createUserId', () => {
	it('가장 큰 값도 2^53-1을 넘지 않는다', () => {
		expect(createUserId(fillWith([0xffffffff, 0xffffffff]))).toBe('9007199254740991');
	});

	it('0이 나오면 다시 뽑는다', () => {
		expect(createUserId(fillWith([0, 0], [0, 7]))).toBe('7');
	});
});

describe('getUserId', () => {
	it('한 번 만든 값을 계속 쓴다', () => {
		const storage = memoryStorage();
		const first = getUserId(() => storage, fillWith([1, 2]));
		expect(getUserId(() => storage, fillWith([3, 4]))).toBe(first);
	});

	it.each(['0', '-5', '1.5', 'abc', '9007199254740992', ''])(
		'저장된 값이 %s이면 새로 만든다',
		(bad) => {
			const storage = memoryStorage({ 'flash-ticket:user-id': bad });
			const id = getUserId(() => storage, fillWith([0, 9]));
			expect(isUserId(id)).toBe(true);
			expect(id).not.toBe(bad);
		}
	);

	it('저장소가 막혀 있어도 같은 화면에서는 같은 값을 쓴다', () => {
		const blocked = () => {
			throw new Error('blocked');
		};
		expect(getUserId(blocked)).toBe(getUserId(blocked));
	});
});
