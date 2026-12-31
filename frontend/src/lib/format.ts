const TIME_ZONE = 'Asia/Seoul';

const count = new Intl.NumberFormat('ko-KR');
const shortDate = new Intl.DateTimeFormat('ko-KR', {
	timeZone: TIME_ZONE,
	month: 'long',
	day: 'numeric',
	weekday: 'short'
});
const year = new Intl.DateTimeFormat('ko-KR', { timeZone: TIME_ZONE, year: 'numeric' });
const time = new Intl.DateTimeFormat('ko-KR', {
	timeZone: TIME_ZONE,
	hour: 'numeric',
	minute: '2-digit'
});

export function formatCount(value: number): string {
	return count.format(value);
}

/** 목록용. 예: `3월 1일 (월)` */
export function formatShortDate(iso: string): string {
	return shortDate.format(new Date(iso));
}

export function formatTime(iso: string): string {
	return time.format(new Date(iso));
}

/** 상세용. 예: `2027년 3월 1일 (월) 오후 7:00` */
export function formatStart(iso: string): string {
	return `${formatFullDate(iso)} ${formatTime(iso)}`;
}

/** 시작한 날 끝나면 시각만 쓴다. */
export function formatEnd(startAt: string, endAt: string): string {
	return formatFullDate(startAt) === formatFullDate(endAt)
		? formatTime(endAt)
		: `${formatShortDate(endAt)} ${formatTime(endAt)}`;
}

function formatFullDate(iso: string): string {
	return `${year.format(new Date(iso))} ${formatShortDate(iso)}`;
}
