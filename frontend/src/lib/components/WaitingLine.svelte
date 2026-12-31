<script lang="ts">
	import type { ShowEvent } from '#lib/api/client.ts';
	import { formatCount, formatShortDate, formatTime } from '#lib/format.ts';
	import { progress, type WaitingState } from '#lib/queue/waiting.ts';
	import LeaveQueue from './LeaveQueue.svelte';
	import QueueLine from './QueueLine.svelte';
	import TapeNumber from './TapeNumber.svelte';

	interface Props {
		queue: Extract<WaitingState, { phase: 'waiting' }>;
		event: ShowEvent | null;
		onleave: () => Promise<boolean>;
		onretry: () => void;
	}

	let { queue, event, onleave, onretry }: Props = $props();

	const position = $derived(queue.position);
	const startRank = $derived(queue.startRank ?? position?.rank ?? 0);
	const current = $derived(queue.confirmed && queue.link === 'live');

	const linkText = $derived.by(() => {
		if (queue.link === 'reconnecting') {
			return position
				? '연결이 끊겨서 다시 잇고 있어요. 지금 보이는 건 마지막으로 확인한 순서예요. 자리는 그대로 있어요.'
				: '연결이 고르지 않아 시간이 걸리고 있어요. 줄을 섰다면 자리는 그대로 있어요.';
		}
		if (position === null) return '잠시만 기다려 주세요.';
		if (!current) return '마지막으로 본 순서예요. 지금 순서를 확인하고 있어요.';
		return position.rank === 0
			? '바로 다음 차례예요. 이 화면을 열어 두세요.'
			: '순서가 바뀌면 바로 보여요. 화면을 닫아도 순서는 그대로지만, 차례가 왔을 때 보고 있지 않으면 지나갈 수 있어요.';
	});
</script>

<section>
	<p class="event">
		{#if event}
			<strong>{event.title}</strong>
			<span>{formatShortDate(event.startAt)} {formatTime(event.startAt)}</span>
		{/if}
	</p>

	{#if position}
		<h1 data-tape={current ? undefined : 'blank'}>
			<span class="sr-only">내 앞에 {formatCount(position.rank)}명</span>
			<span class="before" aria-hidden="true">내 앞에</span>
			<span class="count" aria-hidden="true">
				<TapeNumber value={position.rank} />
				<span class="unit">명</span>
			</span>
		</h1>
	{:else}
		<h1 class="checking">내 순서를 확인하고 있어요</h1>
	{/if}

	<div class="link">
		<p role="status">{linkText}</p>
		{#if queue.link === 'reconnecting'}
			<button class="text-button" onclick={onretry}>지금 다시 연결하기</button>
		{/if}
	</div>

	{#if position}
		<div class="path"><QueueLine ratio={progress(startRank, position.rank)} /></div>
		<dl>
			<div>
				<dt>전체 대기</dt>
				<dd>{formatCount(position.totalWaiting)}명</dd>
			</div>
			<div>
				<dt>줄을 선 뒤 앞에서 줄어든 사람</dt>
				<dd>{formatCount(startRank - position.rank)}명</dd>
			</div>
		</dl>
	{/if}

	<div class="leave">
		<LeaveQueue
			label="줄에서 나가기"
			question="나가면 지금 순서가 사라져요. 다시 줄을 서면 맨 뒤부터 기다려야 해요."
			stay="계속 기다리기"
			{onleave}
		/>
	</div>
</section>

<style>
	section {
		display: grid;
		gap: 1.75rem;
	}

	.event {
		display: flex;
		flex-wrap: wrap;
		gap: 0 0.75rem;
		min-height: 1.7rem;
		padding-top: 0.5rem;
	}

	.event span {
		color: var(--ink-soft);
	}

	h1 {
		--number-height: clamp(10.5rem, 24vw, 19rem);
		display: grid;
		gap: clamp(0.875rem, 2vw, 1.5rem);
	}

	.before,
	.unit {
		font-size: clamp(1.75rem, 5vw, 3.25rem);
		font-weight: 800;
		line-height: 1;
	}

	.count {
		display: flex;
		align-items: flex-end;
		gap: clamp(0.75rem, 2vw, 1.75rem);
	}

	.unit {
		flex: none;
		/* 숫자 아래쪽 쉼표 자리만큼 올려 밑선을 맞춘다 */
		padding-bottom: 0.45em;
	}

	.checking {
		align-content: end;
		min-height: 9rem;
		font-size: clamp(1.75rem, 7vw, 3rem);
		font-weight: 800;
	}

	/* 문구가 바뀌어도 아래 내용이 밀리지 않게 자리를 잡아 둔다 */
	.link {
		min-height: 7.5rem;
		max-width: 36rem;
	}

	dl {
		display: grid;
		gap: 0.25rem;
	}

	dl div {
		display: flex;
		justify-content: space-between;
		gap: 1rem;
	}

	dt {
		color: var(--ink-soft);
	}

	dd {
		font-weight: 700;
		font-variant-numeric: tabular-nums;
		white-space: nowrap;
	}

	.leave {
		max-width: 36rem;
		padding-top: 1.25rem;
		border-top: 1px solid var(--seam);
	}

	@media (min-width: 64rem) {
		section {
			grid-template:
				'event event' auto
				'number link' 1fr
				'number facts' auto
				'path path' auto
				'leave leave' auto / minmax(0, 1fr) 24rem;
			column-gap: 4rem;
		}

		.event {
			grid-area: event;
		}

		h1 {
			grid-area: number;
		}

		.link {
			grid-area: link;
			align-self: end;
			min-height: 0;
		}

		.path {
			grid-area: path;
			margin-top: 1.5rem;
		}

		dl {
			grid-area: facts;
			padding-bottom: 1.25rem;
		}

		.leave {
			grid-area: leave;
			max-width: none;
		}
	}
</style>
