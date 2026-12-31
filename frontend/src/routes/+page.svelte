<script lang="ts">
	import { listEvents, type EventPage, type Result } from '#lib/api/client.ts';
	import EventRow from '#lib/components/EventRow.svelte';
	import Loading from '#lib/components/Loading.svelte';
	import Notice from '#lib/components/Notice.svelte';

	let first = $state(listEvents(0));
	let pages = $state.raw<EventPage[]>([]);
	let more = $state<'idle' | 'loading' | 'failed'>('idle');

	/** 페이지를 넘기는 사이 새 공연이 등록되면 같은 공연이 두 번 올 수 있다. */
	function allEvents(firstPage: EventPage) {
		const events = [firstPage, ...pages].flatMap((page) => page.events);
		return [...new Map(events.map((event) => [event.id, event])).values()];
	}

	async function loadMore() {
		more = 'loading';
		const result: Result<EventPage> = await listEvents(pages.length + 1);
		if (result.ok) pages = [...pages, result.data];
		more = result.ok ? 'idle' : 'failed';
	}
</script>

<svelte:head>
	<title>공연 목록 - 플래시 티켓</title>
</svelte:head>

{#await first}
	<Loading>공연을 불러오고 있어요.</Loading>
{:then result}
	{#if !result.ok}
		<Notice title="공연 목록을 불러오지 못했어요">
			서버와 연결이 잘 되지 않아요. 잠시 뒤에 다시 불러와 주세요.
			{#snippet action()}
				<button class="tape-button" onclick={() => (first = listEvents(0))}>다시 불러오기</button>
			{/snippet}
		</Notice>
	{:else if result.data.events.length === 0}
		<Notice title="아직 올라온 공연이 없어요">새 공연이 등록되면 여기에 보여요.</Notice>
	{:else}
		<h1>어떤 공연을 볼까요?</h1>
		<ul>
			{#each allEvents(result.data) as event (event.id)}
				<li><EventRow {event} /></li>
			{/each}
		</ul>
		{#if !(pages.at(-1) ?? result.data).last}
			<div class="more">
				<button class="text-button" disabled={more === 'loading'} onclick={loadMore}>
					{more === 'loading' ? '불러오고 있어요' : '공연 더 보기'}
				</button>
				<p role="status">
					{more === 'failed' ? '더 불러오지 못했어요. 잠시 뒤에 다시 눌러 주세요.' : ''}
				</p>
			</div>
		{/if}
	{/if}
{/await}

<style>
	h1 {
		padding-block: clamp(1rem, 5vh, 3.5rem) clamp(1.5rem, 4vh, 2.5rem);
		font-size: clamp(1.75rem, 6vw, 2.75rem);
		font-weight: 800;
	}

	ul {
		list-style: none;
		border-top: 1px solid var(--seam);
	}

	li {
		border-bottom: 1px solid var(--seam);
	}

	.more {
		margin-top: 1.5rem;
	}
</style>
