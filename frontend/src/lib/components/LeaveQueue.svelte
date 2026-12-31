<script lang="ts">
	import { tick } from 'svelte';

	interface Props {
		label: string;
		question: string;
		stay: string;
		/** 나가지 못했으면 false */
		onleave: () => Promise<boolean>;
	}

	let { label, question, stay, onleave }: Props = $props();

	let step = $state<'closed' | 'asking' | 'leaving' | 'failed'>('closed');
	let opener = $state<HTMLButtonElement>();
	let stayButton = $state<HTMLButtonElement>();
	const id = $props.id();

	async function open() {
		step = 'asking';
		await tick();
		stayButton?.focus();
	}

	async function close() {
		if (step === 'leaving') return;
		step = 'closed';
		await tick();
		opener?.focus();
	}

	async function leave() {
		step = 'leaving';
		if (!(await onleave())) step = 'failed';
	}
</script>

{#if step === 'closed'}
	<button class="text-button" bind:this={opener} onclick={open}>{label}</button>
{:else}
	<div
		role="alertdialog"
		tabindex="-1"
		aria-labelledby="{id}-question"
		onkeydown={(event) => event.key === 'Escape' && close()}
	>
		<p id="{id}-question">{question}</p>
		<p role="status">
			{step === 'failed' ? '아직 나가지 못했어요. 잠시 뒤에 다시 눌러 주세요.' : ''}
		</p>
		<div class="choices">
			<button
				class="tape-button"
				bind:this={stayButton}
				disabled={step === 'leaving'}
				onclick={close}
			>
				{stay}
			</button>
			<button class="text-button" disabled={step === 'leaving'} onclick={leave}>
				{step === 'leaving' ? '나가고 있어요' : '나가기'}
			</button>
		</div>
	</div>
{/if}

<style>
	div[role='alertdialog'] {
		margin-top: 1rem;
	}

	p {
		max-width: 36rem;
		font-weight: 600;
	}

	.choices {
		display: flex;
		flex-wrap: wrap;
		align-items: center;
		gap: 0.75rem 1.75rem;
		margin-top: 1rem;
	}
</style>
