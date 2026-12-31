/** 백엔드 REST 호출. 던지지 않고 결과 값을 돌려준다. ID는 2^53을 넘을 수 있어 끝까지 문자열로 다룬다. */

export type EventStatus = 'DRAFT' | 'PUBLISHED' | 'CANCELED';

export interface ShowEvent {
	id: string;
	title: string;
	description: string | null;
	startAt: string;
	endAt: string;
	status: EventStatus;
}

export interface EventPage {
	events: ShowEvent[];
	total: number;
	last: boolean;
}

export type QueueStatus =
	{ status: 'WAITING'; rank: number; totalWaiting: number } | { status: 'ELIGIBLE' };

/**
 * - `api`: 서버가 오류로 답했다. 본문이 약속한 형식이 아니면 code는 null이다.
 * - `no-answer`: 연결 실패, 시간 초과, 알아볼 수 없는 응답. 요청이 처리됐는지 알 수 없다.
 */
export type ApiFailure =
	{ kind: 'api'; status: number; code: string | null } | { kind: 'no-answer' };

export type Result<T> = { ok: true; data: T } | { ok: false; failure: ApiFailure };

const TIMEOUT_MS = 10_000;
const LONG_MAX = '9223372036854775807';
const EVENT_STATUSES: readonly unknown[] = ['DRAFT', 'PUBLISHED', 'CANCELED'];

/** 서버 장애라서 처리 여부를 알 수 없는 실패인지. 4xx는 서버가 거절했다고 분명히 답한 것이다. */
export function isOutage(failure: ApiFailure): boolean {
	return failure.kind === 'no-answer' || failure.status >= 500;
}

export function hasCode(failure: ApiFailure, code: string): boolean {
	return failure.kind === 'api' && failure.code === code;
}

/** 백엔드가 받는 양의 Long인지. 숫자로 바꾸면 자릿수를 잃으므로 문자열로 비교한다. */
export function isId(value: string): boolean {
	if (!/^[1-9]\d{0,18}$/.test(value)) return false;
	return value.length < LONG_MAX.length || value <= LONG_MAX;
}

export async function listEvents(page: number, size = 20): Promise<Result<EventPage>> {
	return request(`/events?page=${page}&size=${size}`, parseEventPage);
}

export async function getEvent(id: string): Promise<Result<ShowEvent>> {
	if (!isId(id)) {
		return { ok: false, failure: { kind: 'api', status: 404, code: 'NOT_FOUND' } };
	}
	return request(`/events/${id}`, parseEvent);
}

export async function enterQueue(eventId: string, userId: string): Promise<Result<null>> {
	return request('/queue/enter', () => null, {
		method: 'POST',
		headers: { 'Content-Type': 'application/json' },
		body: JSON.stringify({ eventId, userId })
	});
}

export async function getQueueStatus(
	eventId: string,
	userId: string
): Promise<Result<QueueStatus>> {
	return request(`/queue/status?${queueQuery(eventId, userId)}`, parseQueueStatus);
}

export async function leaveQueue(eventId: string, userId: string): Promise<Result<null>> {
	return request(`/queue?${queueQuery(eventId, userId)}`, () => null, { method: 'DELETE' });
}

export function queueStreamUrl(eventId: string, userId: string): string {
	return `/api/v1/queue/stream?${queueQuery(eventId, userId)}`;
}

export function parseQueueStatus(body: unknown): QueueStatus | undefined {
	if (!isRecord(body)) return undefined;
	if (body.status === 'ELIGIBLE') return { status: 'ELIGIBLE' };
	if (body.status !== 'WAITING' || !isCount(body.rank) || !isCount(body.totalWaiting)) {
		return undefined;
	}
	return { status: 'WAITING', rank: body.rank, totalWaiting: body.totalWaiting };
}

function parseEvent(body: unknown): ShowEvent | undefined {
	if (!isRecord(body)) return undefined;
	const { id, title, description, startAt, endAt, status } = body;
	if (typeof id !== 'string' || typeof title !== 'string') return undefined;
	if (typeof startAt !== 'string' || typeof endAt !== 'string') return undefined;
	if (!EVENT_STATUSES.includes(status)) return undefined;
	return {
		id,
		title,
		description: typeof description === 'string' ? description : null,
		startAt,
		endAt,
		status: status as EventStatus
	};
}

function parseEventPage(body: unknown): EventPage | undefined {
	if (!isRecord(body) || !Array.isArray(body.content)) return undefined;
	const events = body.content.map(parseEvent).filter((event) => event !== undefined);
	return {
		events,
		total: isCount(body.totalElements) ? body.totalElements : events.length,
		last: body.last !== false
	};
}

async function request<T>(
	path: string,
	parse: (body: unknown) => T | undefined,
	init?: RequestInit
): Promise<Result<T>> {
	try {
		const response = await fetch(`/api/v1${path}`, {
			...init,
			signal: AbortSignal.timeout(TIMEOUT_MS)
		});
		const body = await readJson(response);
		if (!response.ok) {
			const code = isRecord(body) && typeof body.code === 'string' ? body.code : null;
			return { ok: false, failure: { kind: 'api', status: response.status, code } };
		}
		const data = parse(body);
		return data === undefined ? { ok: false, failure: { kind: 'no-answer' } } : { ok: true, data };
	} catch {
		return { ok: false, failure: { kind: 'no-answer' } };
	}
}

async function readJson(response: Response): Promise<unknown> {
	const text = await response.text();
	try {
		return JSON.parse(text);
	} catch {
		return undefined;
	}
}

function queueQuery(eventId: string, userId: string): string {
	return new URLSearchParams({ eventId, userId }).toString();
}

function isRecord(value: unknown): value is Record<string, unknown> {
	return typeof value === 'object' && value !== null;
}

function isCount(value: unknown): value is number {
	return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0;
}
