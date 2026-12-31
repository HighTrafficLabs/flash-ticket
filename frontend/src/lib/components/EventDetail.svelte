<script lang="ts">
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { enterQueue, getQueueStatus, type ShowEvent } from '#lib/api/client.ts';
	import { formatEnd } from '#lib/format.ts';
	import { getUserId } from '#lib/identity.ts';
	import { checkInLine, joinQueue, type JoinOutcome } from '#lib/queue/enter.ts';
	import { tapeColor } from '#lib/tape/color.ts';
	import DateLabel from './DateLabel.svelte';

	let { event }: { event: ShowEvent } = $props();

	let step = $state<'idle' | 'entering' | 'checking' | JoinOutcome>('idle');
	const busy = $derived(step === 'entering' || step === 'checking' || step === 'in-line');

	const MESSAGES: Partial<Record<typeof step, string>> = {
		entering: '줄을 서고 있어요.',
		checking: '응답이 늦어서 줄에 섰는지 확인하고 있어요.',
		'not-in-line': '아직 줄에 서지 못했어요. 다시 눌러 주세요.',
		unknown: '줄에 섰는지 아직 확인하지 못했어요. 이미 섰다면 순서는 그대로 있어요.',
		'not-on-sale': '지금은 예매를 받지 않는 공연이에요.',
		'not-found': '공연 정보가 내려갔어요. 목록에서 다시 찾아봐 주세요.'
	};

	const closedText = $derived(
		event.status === 'DRAFT'
			? '아직 예매가 열리지 않았어요.'
			: event.status === 'CANCELED'
				? '취소된 공연이라 예매할 수 없어요.'
				: null
	);

	async function book() {
		const userId = getUserId();
		const api = {
			enter: () => enterQueue(event.id, userId),
			status: () => getQueueStatus(event.id, userId),
			onChecking: () => (step = 'checking'),
			wait: (ms: number) => new Promise<void>((done) => setTimeout(done, ms)),
			random: Math.random
		};
		// 섰는지 모르는 채로 다시 서지 않는다. 확인부터 한다.
		const recheck = step === 'unknown';
		step = recheck ? 'checking' : 'entering';
		step = await (recheck ? checkInLine(api) : joinQueue(api));
		if (step === 'in-line') await goto(resolve('/events/[id]/waiting', { id: event.id }));
	}
</script>

<svelte:head>
	<title>{event.title} - 플래시 티켓</title>
</svelte:head>

<article data-tape={tapeColor(event.id)}>
	<div class="about">
		<DateLabel {event} full />
		<h1 class={{ canceled: event.status === 'CANCELED' }}>{event.title}</h1>
		{#if event.description}<p class="description">{event.description}</p>{/if}
		<p class="schedule">{formatEnd(event.startAt, event.endAt)}에 끝나요</p>
	</div>

	<div class="booking">
		{#if closedText}
			<p class="closed">{closedText}</p>
		{:else}
			<p role="status">
				{MESSAGES[step] ?? '누르면 바로 줄을 서요. 차례가 오면 입장할 수 있어요.'}
			</p>
			{#if step !== 'not-on-sale' && step !== 'not-found'}
				<button class="tape-button" disabled={busy} onclick={book}>
					{busy ? '잠시만요' : step === 'unknown' ? '다시 확인하기' : '예매하기'}
				</button>
			{/if}
		{/if}
	</div>
</article>

<style>
	article {
		display: grid;
		gap: 2.5rem;
		/* 내용이 짧아도 버튼은 화면 아래에 둔다 */
		grid-template-rows: 1fr auto;
		min-height: calc(100dvh - 4.25rem);
		margin-bottom: -3rem;
	}

	.about {
		padding-top: clamp(1rem, 5vh, 3.5rem);
	}

	h1 {
		margin-top: 1.25rem;
		font-size: clamp(2.25rem, 10vw, 4.5rem);
		font-weight: 800;
		line-height: 1.12;
		letter-spacing: -0.035em;
	}

	.canceled {
		color: var(--ink-soft);
		text-decoration: line-through;
		text-decoration-thickness: 0.06em;
	}

	.description {
		max-width: 38rem;
		margin-top: 1.5rem;
		white-space: pre-line;
	}

	.schedule {
		margin-top: 1.5rem;
		color: var(--ink-soft);
	}

	/* 휴대폰에서는 화면 아래 끝까지 붙인 테이프가 버튼이다 */
	.booking {
		position: sticky;
		bottom: 0;
		margin-inline: calc(-1 * var(--gutter));
		padding: 0.75rem var(--gutter) calc(0.75rem + env(safe-area-inset-bottom));
		background: var(--floor);
	}

	.booking p {
		padding-bottom: 0.625rem;
		font-size: 1rem;
	}

	.closed {
		font-weight: 600;
	}

	.booking .tape-button {
		width: calc(100% + 2 * var(--gutter));
		min-height: 4rem;
		margin-inline: calc(-1 * var(--gutter));
		font-size: 1.25rem;
	}

	@media (min-width: 64rem) {
		article {
			grid-template: auto / 1fr 22rem;
			align-items: end;
			gap: 5rem;
			min-height: 0;
			margin-bottom: 0;
		}

		.booking {
			position: static;
			margin: 0;
			padding: 0;
		}

		.booking .tape-button {
			width: 100%;
			margin: 0;
		}
	}
</style>
