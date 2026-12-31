<script lang="ts">
	import { isId } from '#lib/api/client.ts';
	import EventMissing from '#lib/components/EventMissing.svelte';
	import WaitingRoom from '#lib/components/WaitingRoom.svelte';
	import type { PageProps } from './$types';

	let { params }: PageProps = $props();
</script>

{#if isId(params.id)}
	{#key params.id}<WaitingRoom eventId={params.id} />{/key}
{:else}
	<EventMissing />
{/if}
