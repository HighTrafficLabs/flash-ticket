import { parseQueueStatus, queueStreamUrl } from '#lib/api/client.ts';
import type { StreamHandlers } from './session.ts';

/**
 * 대기열 SSE를 연다. EventSource의 자동 재연결은 모두가 같은 간격으로 몰리므로 쓰지 않고, 끊기면 바로 닫아 세션에 맡긴다.
 */
export function openQueueStream(
	eventId: string,
	userId: string,
	handlers: StreamHandlers
): { close(): void } {
	const source = new EventSource(queueStreamUrl(eventId, userId));
	source.addEventListener('status', (event: MessageEvent<string>) => {
		const status = parseQueueStatus(parseJson(event.data));
		if (status) handlers.onStatus(status);
	});
	source.addEventListener('queue-error', (event: MessageEvent<string>) => {
		handlers.onQueueError(errorCode(parseJson(event.data)));
	});
	source.onerror = () => {
		source.close();
		handlers.onDisconnect();
	};
	return source;
}

function errorCode(body: unknown): string {
	return typeof body === 'object' && body !== null && 'code' in body ? String(body.code) : '';
}

function parseJson(text: string): unknown {
	try {
		return JSON.parse(text);
	} catch {
		return undefined;
	}
}
