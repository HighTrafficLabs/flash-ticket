<script lang="ts">
	import { onMount, tick, untrack } from 'svelte';
	import { goto } from '$app/navigation';
	import { resolve } from '$app/paths';
	import { getEvent, getQueueStatus, leaveQueue, type ShowEvent } from '#lib/api/client.ts';
	import { formatCount } from '#lib/format.ts';
	import { getUserId } from '#lib/identity.ts';
	import { shouldAnnounce, type Announcement } from '#lib/queue/announce.ts';
	import { readRecord, writeRecord } from '#lib/queue/record.ts';
	import { WaitingSession } from '#lib/queue/session.ts';
	import { openQueueStream } from '#lib/queue/stream.ts';
	import { initialState, toRecord, type WaitingState } from '#lib/queue/waiting.ts';
	import { tapeColor } from '#lib/tape/color.ts';
	import Admitted from './Admitted.svelte';
	import EventMissing from './EventMissing.svelte';
	import Notice from './Notice.svelte';
	import WaitingLine from './WaitingLine.svelte';

	let { eventId }: { eventId: string } = $props();

	// 다른 공연으로 옮기면 화면을 새로 만들므로 eventId는 바뀌지 않는다.
	const id = untrack(() => eventId);
	const userId = getUserId();

	let queue = $state.raw<WaitingState>(initialState(readRecord(id)));
	/** 공연 정보는 제목을 보여 줄 때만 쓴다. 불러오지 못해도 대기는 이어진다. */
	let event = $state.raw<ShowEvent | null>(null);
	let missing = $state(false);
	let announcement = $state('');
	let announced: Announcement | null = null;
	let root = $state<HTMLElement>();

	const session = new WaitingSession({
		initial: untrack(() => queue),
		openStream: (handlers) => openQueueStream(id, userId, handlers),
		fetchStatus: () => getQueueStatus(id, userId),
		onUpdate: update
	});

	const eventHref = resolve('/events/[id]', { id });
	const title = $derived.by(() => {
		if (queue.phase === 'admitted') return '입장했어요';
		if (queue.phase === 'absent') return '줄에 없음';
		if (queue.position === null) return '순서 확인 중';
		return queue.position.rank === 0
			? '바로 다음 차례예요'
			: `내 앞에 ${formatCount(queue.position.rank)}명`;
	});

	function update(next: WaitingState) {
		const phaseChanged = next.phase !== queue.phase;
		queue = next;
		writeRecord(id, toRecord(next));
		if (next.phase === 'waiting' && next.confirmed && next.position) {
			announce(next.position.rank);
		}
		if (phaseChanged) {
			// 화면이 통째로 바뀌므로 새 제목부터 읽히게 한다.
			void tick().then(() => {
				const heading = root?.querySelector('h1');
				heading?.setAttribute('tabindex', '-1');
				heading?.focus();
			});
		}
	}

	function announce(rank: number) {
		const now = Date.now();
		if (!shouldAnnounce(announced, rank, now)) return;
		announced = { rank, at: now };
		announcement = rank === 0 ? '바로 다음 차례예요.' : `내 앞에 ${formatCount(rank)}명이 있어요.`;
	}

	/** 나가는 중에는 스트림이 먼저 '줄에 없음'을 알려 화면이 바뀌지 않도록 멈춘다. */
	async function leave(): Promise<boolean> {
		session.stop();
		const result = await leaveQueue(id, userId);
		if (!result.ok) {
			session.start();
			return false;
		}
		writeRecord(id, null);
		await goto(eventHref, { replace: true });
		return true;
	}

	function resume() {
		if (document.visibilityState === 'visible') session.retryNow();
	}

	onMount(() => {
		session.start();
		void getEvent(id).then((result) => {
			if (result.ok) {
				event = result.data;
			} else if (result.failure.kind === 'api' && result.failure.status === 404) {
				session.stop();
				missing = true;
			}
		});
		return () => session.stop();
	});
</script>

<svelte:window ononline={resume} />
<svelte:document onvisibilitychange={resume} />

<svelte:head>
	{#if !missing}<title>{title} - {event?.title ?? '플래시 티켓'}</title>{/if}
</svelte:head>

{#if missing}
	<EventMissing />
{:else}
	<div bind:this={root} data-tape={tapeColor(id)}>
		{#if queue.phase === 'waiting'}
			<WaitingLine {queue} {event} onleave={leave} onretry={() => session.retryNow()} />
		{:else if queue.phase === 'admitted'}
			<Admitted {event} onleave={leave} />
		{:else}
			<Notice title={queue.wasAdmitted ? '입장할 수 있는 시간이 지났어요' : '지금은 줄에 없어요'}>
				{queue.wasAdmitted
					? '차례가 다음 분에게 넘어갔어요. 공연 화면에서 다시 줄을 설 수 있어요.'
					: '아직 줄을 서지 않았거나 차례가 지났을 수 있어요. 공연 화면에서 줄을 설 수 있어요.'}
				{#snippet action()}
					<a class="tape-button" href={eventHref}>공연 화면으로 가기</a>
				{/snippet}
			</Notice>
		{/if}
	</div>
{/if}

<p class="sr-only" role="status">{announcement}</p>
