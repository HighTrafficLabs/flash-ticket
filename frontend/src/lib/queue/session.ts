import { hasCode, type QueueStatus, type Result } from '#lib/api/client.ts';
import { retryDelay, rolloverDelay } from './backoff.ts';
import {
	applyAbsent,
	applyFirstStatus,
	applyStatus,
	initialState,
	withLink,
	type WaitingState
} from './waiting.ts';

/**
 * 이만큼 조용하면 끊긴 연결로 본다. 중간의 프록시나 이동통신망은 끊긴 것을 알려 주지 않기도 한다. 서버는 2초마다 상태를
 * 보내지만, 저장소가 잠깐 끊기면 세 번까지 참느라 9초쯤 조용할 수 있어 그보다 길게 잡는다.
 */
const SILENCE_MS = 12_000;
/**
 * 이보다 오래 유지된 스트림은 제대로 이어진 것으로 보고 연속 실패를 처음부터 다시 센다. 그 뒤에 닫히면 서버의 정상 종료(약
 * 5분)로 본다.
 */
const STABLE_MS = 30_000;
/** 정상 종료 뒤 새 연결이 이 안에 이어지면 화면에 재연결을 알리지 않는다. */
const QUIET_ROLLOVER_MS = 5_000;
const ADMISSION_CHECK_MS = 20_000;

export interface StreamHandlers {
	onStatus(status: QueueStatus): void;
	onQueueError(code: string): void;
	onDisconnect(): void;
}

export interface SessionOptions {
	initial: WaitingState;
	openStream(handlers: StreamHandlers): { close(): void };
	fetchStatus(): Promise<Result<QueueStatus>>;
	requestLeave(): Promise<Result<null>>;
	/** 서버 메시지가 올 때마다 부른다. 상태가 그대로여도 부른다. */
	onUpdate(state: WaitingState): void;
	random?: () => number;
}

/**
 * 대기열 스트림을 이어 가는 세션.
 *
 * 끊기면 흩어진 간격으로 다시 연결하고, 직전 연결이 실패했으면 스트림보다 먼저 `/status`를 물어본다. EventSource는 HTTP
 * 오류의 내용을 알려 주지 않아서, 줄에서 빠진 것과 서버 장애를 구분하려면 따로 물어야 한다.
 */
export class WaitingSession {
	#state: WaitingState;
	#stream: { close(): void } | null = null;
	#openedAt = 0;
	#failures = 0;
	#retry: ReturnType<typeof setTimeout> | undefined;
	#silence: ReturnType<typeof setTimeout> | undefined;
	#notice: ReturnType<typeof setTimeout> | undefined;
	/** stop() 이후 도착한 응답을 버리기 위한 번호 */
	#run = 0;
	readonly #options: SessionOptions;
	readonly #random: () => number;

	constructor(options: SessionOptions) {
		this.#options = options;
		this.#random = options.random ?? Math.random;
		this.#state = options.initial;
	}

	start(): void {
		this.stop();
		if (this.#state.phase === 'waiting') this.#connect();
		else if (this.#state.phase === 'admitted') this.#watchAdmission();
	}

	stop(): void {
		this.#run++;
		this.#closeStream();
		clearTimeout(this.#retry);
		clearTimeout(this.#notice);
		this.#retry = undefined;
	}

	/**
	 * 줄에서 나간다. 나가는 중에는 스트림이 먼저 '줄에 없음'을 알려 화면이 바뀌지 않도록 멈춘다. 답을 기다리는 사이 stop()이
	 * 불렸으면 화면이 이미 사라진 것이라, 나가지 못했어도 다시 잇지 않고 `stopped`로 알린다.
	 */
	async leave(): Promise<{ left: boolean; stopped: boolean }> {
		this.stop();
		const run = this.#run;
		const { ok: left } = await this.#options.requestLeave();
		const stopped = run !== this.#run;
		if (!left && !stopped) this.start();
		return { left, stopped };
	}

	/** 재시도를 기다리는 중이면 지금 시도한다. 네트워크가 돌아왔거나 사용자가 눌렀을 때 쓴다. */
	retryNow(): void {
		if (this.#retry === undefined || this.#state.phase !== 'waiting') return;
		clearTimeout(this.#retry);
		this.#retry = undefined;
		void this.#recover();
	}

	#connect(): void {
		this.#openedAt = Date.now();
		let apply = applyFirstStatus;
		this.#listenForSilence();
		this.#stream = this.#options.openStream({
			onStatus: (status) => {
				this.#listenForSilence();
				clearTimeout(this.#notice);
				if (Date.now() - this.#openedAt >= STABLE_MS) this.#failures = 0;
				this.#receive(apply(this.#state, status), 'live');
				apply = applyStatus;
			},
			onQueueError: (code) => {
				if (code === 'NOT_IN_QUEUE') this.#finishAbsent();
				else this.#fail();
			},
			onDisconnect: () => {
				if (Date.now() - this.#openedAt >= STABLE_MS) this.#rollOver();
				else this.#fail();
			}
		});
	}

	#receive(state: WaitingState, link: 'live' | 'reconnecting'): void {
		this.#update(withLink(state, link));
		if (this.#state.phase === 'admitted') {
			this.stop();
			this.#watchAdmission();
		}
	}

	#rollOver(): void {
		this.#closeStream();
		this.#failures = 0;
		this.#notice = setTimeout(
			() => this.#update(withLink(this.#state, 'reconnecting')),
			QUIET_ROLLOVER_MS
		);
		this.#schedule(rolloverDelay(this.#random), () => this.#connect());
	}

	#fail(): void {
		this.#closeStream();
		clearTimeout(this.#notice);
		this.#failures++;
		this.#update(withLink(this.#state, 'reconnecting'));
		this.#schedule(retryDelay(this.#failures, this.#random), () => void this.#recover());
	}

	async #recover(): Promise<void> {
		const run = this.#run;
		const result = await this.#options.fetchStatus();
		if (run !== this.#run) return;

		if (result.ok) {
			this.#receive(applyFirstStatus(this.#state, result.data), 'reconnecting');
			if (this.#state.phase === 'waiting') this.#connect();
		} else if (hasCode(result.failure, 'NOT_IN_QUEUE')) {
			this.#finishAbsent();
		} else {
			this.#fail();
		}
	}

	/**
	 * 입장 자격은 시간이 지나면 사라지는데 스트림은 이미 닫혔다. 화면이 거짓말을 하지 않도록 가끔 확인한다. 기다리는 중이라는
	 * 답은 자격이 끝난 뒤 다른 탭에서 다시 줄을 섰다는 뜻이라, 그 줄에서 처음부터 다시 기다린다.
	 */
	#watchAdmission(): void {
		const run = this.#run;
		this.#schedule(ADMISSION_CHECK_MS * (1 + this.#random()), () => {
			void this.#options.fetchStatus().then((result) => {
				if (run !== this.#run) return;
				if (result.ok && result.data.status === 'WAITING') {
					this.#update(applyStatus(initialState(null), result.data));
					this.#connect();
				} else if (!result.ok && hasCode(result.failure, 'NOT_IN_QUEUE')) {
					this.#finishAbsent();
				} else {
					this.#watchAdmission();
				}
			});
		});
	}

	#finishAbsent(): void {
		this.stop();
		this.#update(applyAbsent(this.#state));
	}

	#listenForSilence(): void {
		clearTimeout(this.#silence);
		this.#silence = setTimeout(() => this.#fail(), SILENCE_MS);
	}

	#closeStream(): void {
		clearTimeout(this.#silence);
		this.#stream?.close();
		this.#stream = null;
	}

	#schedule(delay: number, action: () => void): void {
		clearTimeout(this.#retry);
		this.#retry = setTimeout(() => {
			this.#retry = undefined;
			action();
		}, delay);
	}

	#update(state: WaitingState): void {
		this.#state = state;
		this.#options.onUpdate(state);
	}
}
