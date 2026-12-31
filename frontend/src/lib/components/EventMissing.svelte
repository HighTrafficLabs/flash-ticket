<script lang="ts">
	import { resolve } from '$app/paths';
	import Notice from './Notice.svelte';
</script>

<svelte:head><title>없는 공연 - 플래시 티켓</title></svelte:head>

<Notice title="공연을 찾을 수 없어요">
	주소가 바뀌었거나 내려간 공연이에요.
	{#snippet action()}
		<a class="tape-button" href={resolve('/')}>공연 목록 보기</a>
	{/snippet}
</Notice>
