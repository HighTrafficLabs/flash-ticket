/**
 * e2e용 가짜 백엔드. 실제 API와 같은 응답을 내고 스트림도 실제로 흘려보낸다. 테스트는 `/__mock`으로 공연을 만들고 줄을
 * 움직인다. 사용자는 구분하지 않으므로 테스트마다 다른 공연을 쓴다.
 */
import { createServer, type IncomingMessage, type ServerResponse } from 'node:http';

export interface MockQueue {
	state: 'absent' | 'waiting' | 'eligible';
	rank: number;
	totalWaiting: number;
	/** 저장소 장애. 열린 스트림을 끊고 모든 대기열 요청에 503으로 답한다. */
	down: boolean;
	/** 줄에는 세우고 응답만 503으로 돌려준다. */
	loseEnterResponse: boolean;
	enterCalls: number;
}

export interface MockShow {
	id: string;
	title: string;
	description: string | null;
	startAt: string;
	endAt: string;
	status: 'DRAFT' | 'PUBLISHED' | 'CANCELED';
	queue: MockQueue;
}

const shows = new Map<string, MockShow>();
const streams = new Map<ServerResponse, string>();

const server = createServer((request, response) => {
	handle(request, response).catch((error: unknown) => {
		console.error(error);
		response.writeHead(500).end();
	});
});

async function handle(request: IncomingMessage, response: ServerResponse): Promise<void> {
	const url = new URL(request.url ?? '/', 'http://mock');
	const route = `${request.method} ${url.pathname}`;

	if (route === 'POST /__mock/shows') {
		const show = (await readBody(request)) as MockShow;
		shows.set(show.id, show);
		return json(response, 201, show);
	}
	if (request.method === 'PATCH' && url.pathname.startsWith('/__mock/queue/')) {
		const show = shows.get(url.pathname.slice('/__mock/queue/'.length));
		if (!show) return json(response, 404, null);
		Object.assign(show.queue, await readBody(request));
		for (const [stream, id] of streams) {
			if (id !== show.id) continue;
			if (show.queue.down) stream.destroy();
			else push(stream, show.queue);
		}
		return json(response, 200, show.queue);
	}

	if (route === 'GET /api/v1/events') {
		const content = [...shows.values()].map(toEvent);
		return json(response, 200, { content, totalElements: content.length, last: true });
	}
	if (request.method === 'GET' && url.pathname.startsWith('/api/v1/events/')) {
		const show = shows.get(url.pathname.slice('/api/v1/events/'.length));
		return show ? json(response, 200, toEvent(show)) : fail(response, 404, 'NOT_FOUND');
	}

	if (route === 'POST /api/v1/queue/enter') {
		const { eventId, userId } = (await readBody(request)) as { eventId: string; userId: string };
		const show = shows.get(eventId);
		if (!show) return fail(response, 404, 'NOT_FOUND');
		const { queue } = show;
		queue.enterCalls++;
		if (queue.loseEnterResponse) {
			queue.state = 'waiting';
			return fail(response, 503, 'QUEUE_UNAVAILABLE');
		}
		if (queue.down) return fail(response, 503, 'QUEUE_UNAVAILABLE');
		if (show.status !== 'PUBLISHED') return fail(response, 409, 'EVENT_NOT_ON_SALE');
		if (queue.state !== 'absent') return fail(response, 409, 'ALREADY_IN_QUEUE');
		queue.state = 'waiting';
		const entered = { eventId, userId, status: 'WAITING', rank: queue.rank, enteredAt: Date.now() };
		return json(response, 201, entered);
	}

	const queue = shows.get(url.searchParams.get('eventId') ?? '')?.queue;
	if (route === 'GET /api/v1/queue/status') {
		if (!queue || queue.state === 'absent') return fail(response, 404, 'NOT_IN_QUEUE');
		if (queue.down) return fail(response, 503, 'QUEUE_UNAVAILABLE');
		return json(response, 200, toStatus(queue));
	}
	if (route === 'GET /api/v1/queue/stream') {
		if (queue?.down) {
			response.destroy();
			return;
		}
		response.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache' });
		const timer = setInterval(() => queue && push(response, queue), 1_000);
		response.on('close', () => {
			clearInterval(timer);
			streams.delete(response);
		});
		streams.set(response, url.searchParams.get('eventId') ?? '');
		push(response, queue ?? null);
		return;
	}
	if (route === 'DELETE /api/v1/queue') {
		if (queue?.down) return fail(response, 503, 'QUEUE_UNAVAILABLE');
		if (queue) queue.state = 'absent';
		response.writeHead(204).end();
		return;
	}
	json(response, 404, null);
}

function push(stream: ServerResponse, queue: MockQueue | null): void {
	if (!queue || queue.state === 'absent') {
		stream.end(`event:queue-error\ndata:{"code":"NOT_IN_QUEUE","message":"not in queue"}\n\n`);
		return;
	}
	stream.write(`event:status\ndata:${JSON.stringify(toStatus(queue))}\n\n`);
	if (queue.state === 'eligible') stream.end();
}

function toStatus(queue: MockQueue) {
	return queue.state === 'eligible'
		? { status: 'ELIGIBLE', rank: null, totalWaiting: null, estimatedWaitSeconds: null }
		: {
				status: 'WAITING',
				rank: queue.rank,
				totalWaiting: queue.totalWaiting,
				estimatedWaitSeconds: 3
			};
}

function toEvent({ id, title, description, startAt, endAt, status }: MockShow) {
	return { id, title, description, startAt, endAt, status };
}

async function readBody(request: IncomingMessage): Promise<unknown> {
	let text = '';
	for await (const chunk of request) text += String(chunk);
	return JSON.parse(text);
}

function json(response: ServerResponse, status: number, body: unknown): void {
	response.writeHead(status, { 'Content-Type': 'application/json' }).end(JSON.stringify(body));
}

function fail(response: ServerResponse, status: number, code: string): void {
	json(response, status, { code, message: code, timestamp: new Date().toISOString() });
}

server.listen(Number(process.env.PORT ?? 4174));
