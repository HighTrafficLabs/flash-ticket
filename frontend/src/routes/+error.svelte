<script lang="ts">
	import { page } from '$app/state';
	import { resolve } from '$app/paths';
	import Notice from '#lib/components/Notice.svelte';

	const missing = $derived(page.status === 404);
</script>

<svelte:head>
	<title>{missing ? '없는 페이지' : '화면을 열지 못함'} - 플래시 티켓</title>
</svelte:head>

<Notice title={missing ? '없는 페이지예요' : '화면을 열지 못했어요'}>
	{missing ? '주소가 바뀌었거나 사라진 페이지예요.' : '잠시 뒤에 다시 열어 주세요.'}
	{#snippet action()}
		<a class="tape-button" href={resolve('/')}>공연 목록 보기</a>
	{/snippet}
</Notice>
