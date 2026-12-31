/** 로그인이 생기기 전까지 쓰는 임시 사용자 ID. 브라우저마다 한 번 만들어 localStorage에 둔다. */

const KEY = 'flash-ticket:user-id';
const MAX = 2n ** 53n - 1n;

export type RandomFill = (words: Uint32Array<ArrayBuffer>) => unknown;

/** 저장소를 쓸 수 없으면 줄을 서도 새로고침 때 순서를 잃으므로, 최소한 화면이 살아 있는 동안은 같은 값을 쓴다. */
let fallback: string | undefined;

export function getUserId(
	storage: () => Storage = () => localStorage,
	fill: RandomFill = (words) => crypto.getRandomValues(words)
): string {
	try {
		const saved = storage().getItem(KEY);
		if (saved !== null && isUserId(saved)) return saved;
		const created = fallback ?? createUserId(fill);
		storage().setItem(KEY, created);
		return created;
	} catch {
		fallback ??= createUserId(fill);
		return fallback;
	}
}

/** 1 이상 2^53-1 이하의 무작위 정수. */
export function createUserId(fill: RandomFill): string {
	const words = new Uint32Array(2);
	let id = 0n;
	while (id === 0n) {
		fill(words);
		id = ((BigInt(words[0]) << 32n) | BigInt(words[1])) & MAX;
	}
	return id.toString();
}

export function isUserId(value: string): boolean {
	return /^[1-9]\d{0,15}$/.test(value) && BigInt(value) <= MAX;
}
