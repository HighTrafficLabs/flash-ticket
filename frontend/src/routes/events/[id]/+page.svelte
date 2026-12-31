<script lang="ts">
	import { getEvent, isOutage } from '#lib/api/client.ts';
	import EventMissing from '#lib/components/EventMissing.svelte';
	import EventDetail from '#lib/components/EventDetail.svelte';
	import Loading from '#lib/components/Loading.svelte';
	import Notice from '#lib/components/Notice.svelte';
	import type { PageProps } from './$types';

	let { params }: PageProps = $props();
	let event = $derived(getEvent(params.id));
</script>

<!-- 공연을 불러오면 EventDetail이 제목을 바꾼다 -->
<svelte:head><title>공연 - 플래시 티켓</title></svelte:head>

{#await event}
	<Loading>공연을 불러오고 있어요.</Loading>
{:then result}
	{#if result.ok}
		{#key result.data.id}<EventDetail event={result.data} />{/key}
	{:else if isOutage(result.failure)}
		<Notice title="공연 정보를 불러오지 못했어요">
			서버와 연결이 잘 되지 않아요. 잠시 뒤에 다시 불러와 주세요.
			{#snippet action()}
				<button class="tape-button" onclick={() => (event = getEvent(params.id))}>
					다시 불러오기
				</button>
			{/snippet}
		</Notice>
	{:else}
		<EventMissing />
	{/if}
{/await}
