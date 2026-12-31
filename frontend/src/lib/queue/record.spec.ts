import { expect, it } from 'vitest';
import { readRecord, writeRecord } from './record.ts';

const KEY = 'flash-ticket:queue:77';
const record = { startRank: 142, lastRank: 91, totalWaiting: 1204 };

function storageWith(saved?: string) {
	const items = new Map(saved === undefined ? [] : [[KEY, saved]]);
	const storage = {
		getItem: (key: string) => items.get(key) ?? null,
		setItem: (key: string, value: string) => void items.set(key, value),
		removeItem: (key: string) => void items.delete(key)
	} as Storage;
	return () => storage;
}

it('공연마다 따로 저장하고 지운다', () => {
	const storage = storageWith();
	writeRecord('77', record, storage);
	expect(readRecord('77', storage)).toEqual(record);
	expect(readRecord('78', storage)).toBeNull();
	writeRecord('77', null, storage);
	expect(readRecord('77', storage)).toBeNull();
});

it.each([
	['깨진 JSON', '{'],
	['빠진 값', '{"startRank":10,"lastRank":3}'],
	['음수', '{"startRank":10,"lastRank":-1,"totalWaiting":5}'],
	['출발점보다 뒤에 있는 순번', '{"startRank":3,"lastRank":10,"totalWaiting":20}']
])('믿을 수 없는 기록은 버린다: %s', (_name, saved) => {
	expect(readRecord('77', storageWith(saved))).toBeNull();
});

it('저장소가 막혀 있어도 던지지 않는다', () => {
	const blocked = () => {
		throw new Error('blocked');
	};
	expect(readRecord('77', blocked)).toBeNull();
	expect(() => writeRecord('77', record, blocked)).not.toThrow();
});
