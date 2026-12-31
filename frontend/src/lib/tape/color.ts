/** 무대에서는 장면마다 다른 색 테이프로 자리를 표시한다. 공연마다 색을 하나 정해 목록부터 입장까지 따라가게 한다. */
export const TAPE_COLORS = ['red', 'orange', 'green', 'blue', 'pink'] as const;

export type TapeColor = (typeof TAPE_COLORS)[number];

/** 같은 ID는 언제나 같은 색이다. ID의 뒷자리는 고르지 않아 전체를 섞는다(FNV-1a에 MurmurHash3 마무리). */
export function tapeColor(eventId: string): TapeColor {
	let hash = 0x811c9dc5;
	for (const char of eventId) hash = Math.imul(hash ^ char.charCodeAt(0), 0x01000193) >>> 0;
	hash = Math.imul(hash ^ (hash >>> 16), 0x85ebca6b);
	hash = Math.imul(hash ^ (hash >>> 13), 0xc2b2ae35);
	return TAPE_COLORS[((hash ^ (hash >>> 16)) >>> 0) % TAPE_COLORS.length];
}
