import { expect, test as base, type Page } from '@playwright/test';
import type { MockQueue, MockShow } from './mock-backend.ts';

const MOCK = 'http://localhost:4174/__mock';

interface Stage {
	show: MockShow;
	queue: (change: Partial<MockQueue>) => Promise<MockQueue>;
}

const test = base.extend<{ open: (show?: Partial<MockShow>) => Promise<Stage> }>({
	open: async ({ request }, use) => {
		await use(async (overrides = {}) => {
			const id = `8${Math.random().toString().slice(2, 17).padEnd(17, '3')}`;
			const show: MockShow = {
				id,
				title: `겨울 음악회 ${id.slice(-6)}`,
				description: '한 해를 보내며 듣는 실내악이에요.',
				startAt: '2027-03-01T19:00:00+09:00',
				endAt: '2027-03-01T21:00:00+09:00',
				status: 'PUBLISHED',
				queue: {
					state: 'absent',
					rank: 142,
					totalWaiting: 1204,
					down: false,
					loseEnterResponse: false,
					enterCalls: 0
				},
				...overrides
			};
			await request.post(`${MOCK}/shows`, { data: show });
			return {
				show,
				queue: async (change) => {
					const response = await request.patch(`${MOCK}/queue/${id}`, { data: change });
					return (await response.json()) as MockQueue;
				}
			};
		});
	}
});

const ahead = (page: Page, count: string) =>
	expect(page.getByRole('heading', { level: 1 })).toContainText(`내 앞에 ${count}명`);

async function lineUp(page: Page, show: MockShow) {
	await page.goto(`/events/${show.id}`);
	await page.getByRole('button', { name: '예매하기' }).click();
	await expect(page).toHaveURL(`/events/${show.id}/waiting`);
}

test('목록에서 공연을 골라 줄을 서고 입장한다', async ({ page, open }) => {
	const { show, queue } = await open();
	await page.goto('/');
	await page.getByRole('link', { name: show.title }).click();
	await expect(page.getByRole('heading', { name: show.title })).toBeVisible();
	await page.getByRole('button', { name: '예매하기' }).click();

	await expect(page).toHaveURL(`/events/${show.id}/waiting`);
	await ahead(page, '142');
	await expect(page.getByText('1,204명')).toBeVisible();

	await queue({ rank: 37, totalWaiting: 1099 });
	await ahead(page, '37');
	await expect(page.getByText('105명')).toBeVisible();

	await queue({ state: 'eligible' });
	const heading = page.getByRole('heading', { name: '입장했어요' });
	await expect(heading).toBeFocused();
	await expect(page.getByText('좌석을 고르는 화면은 아직 만들고 있어요')).toBeVisible();
	await expect(page.getByRole('status')).toHaveText('입장했어요.');
});

test('대기 중에 새로고침해도 순서와 진행이 이어진다', async ({ page, open }) => {
	const { show, queue } = await open();
	await lineUp(page, show);
	await ahead(page, '142');
	await queue({ rank: 100 });
	await ahead(page, '100');

	await page.reload();
	await ahead(page, '100');
	await expect(page.getByText('42명', { exact: true })).toBeVisible();
	await queue({ rank: 60 });
	await ahead(page, '60');
	expect((await queue({})).enterCalls).toBe(1);
});

test('연결이 끊기면 마지막 순서를 남기고 다시 이어 간다', async ({ page, open }) => {
	const { show, queue } = await open();
	await lineUp(page, show);
	await ahead(page, '142');

	await queue({ down: true });
	await expect(page.getByText('자리는 그대로 있어요')).toBeVisible();
	await ahead(page, '142');

	await queue({ down: false, rank: 120 });
	await ahead(page, '120');
	await expect(page.getByText('자리는 그대로 있어요')).toBeHidden({ timeout: 20_000 });
});

test('늦게 온 메시지는 순서를 되돌리지 않는다', async ({ page, open }) => {
	const { show, queue } = await open();
	await lineUp(page, show);
	await queue({ rank: 90 });
	await ahead(page, '90');
	await queue({ rank: 130, totalWaiting: 7777 });
	await queue({ rank: 89, totalWaiting: 1000 });
	await ahead(page, '89');
	await queue({ rank: 130, totalWaiting: 7777 });
	await page.waitForTimeout(1_500);
	await ahead(page, '89');
	await expect(page.getByText('7,777명')).toBeHidden();
});

test('줄을 선 응답을 놓치면 다시 서지 않고 확인해서 들어간다', async ({ page, open }) => {
	const { show, queue } = await open();
	await queue({ loseEnterResponse: true });
	await lineUp(page, show);
	await ahead(page, '142');
	expect((await queue({})).enterCalls).toBe(1);
});

test('이미 줄에 있으면 바로 대기 화면으로 간다', async ({ page, open }) => {
	const { show, queue } = await open();
	await queue({ state: 'waiting', rank: 5 });
	await lineUp(page, show);
	await ahead(page, '5');
});

test('확인한 뒤에만 줄에서 나간다', async ({ page, open }) => {
	const { show, queue } = await open();
	await lineUp(page, show);
	await page.getByRole('button', { name: '줄에서 나가기' }).click();
	const stay = page.getByRole('button', { name: '계속 기다리기' });
	await expect(stay).toBeFocused();
	await page.keyboard.press('Escape');
	await expect(page.getByRole('button', { name: '줄에서 나가기' })).toBeFocused();
	expect((await queue({})).state).toBe('waiting');

	await page.getByRole('button', { name: '줄에서 나가기' }).click();
	await page.getByRole('button', { name: '나가기', exact: true }).click();
	await expect(page).toHaveURL(`/events/${show.id}`);
	expect((await queue({})).state).toBe('absent');
});

for (const status of [204, 503]) {
	test(`나가기 응답(${status})을 기다리다 옮겨 간 화면을 건드리지 않는다`, async ({
		page,
		open
	}) => {
		const { show } = await open();
		let answer = () => {};
		const held = new Promise<void>((done) => (answer = done));
		await page.route('**/api/v1/queue?*', async (route) => {
			await held;
			await route.fulfill({ status });
		});
		await lineUp(page, show);
		await ahead(page, '142');
		await page.getByRole('button', { name: '줄에서 나가기' }).click();
		await page.getByRole('button', { name: '나가기', exact: true }).click();
		await page.getByRole('link', { name: '플래시 티켓' }).click();
		await expect(page.getByRole('link', { name: show.title })).toBeVisible();

		const streams: string[] = [];
		page.on('request', (request) => {
			if (request.url().includes('/queue/stream')) streams.push(request.url());
		});
		const answered = page.waitForResponse((response) => response.request().method() === 'DELETE');
		answer();
		await answered;
		await page.waitForTimeout(500);
		await expect(page).toHaveURL('/');
		expect(streams).toEqual([]);
	});
}

test('예매할 수 없는 상태를 알려 준다', async ({ page, open }) => {
	const draft = await open({ status: 'DRAFT' });
	await page.goto(`/events/${draft.show.id}`);
	await expect(page.getByText('아직 예매가 열리지 않았어요')).toBeVisible();
	await expect(page.getByRole('button')).toHaveCount(0);

	const canceled = await open({ status: 'CANCELED' });
	await page.goto(`/events/${canceled.show.id}`);
	await expect(page.getByText('취소된 공연이라 예매할 수 없어요')).toBeVisible();

	await page.goto('/events/123');
	await expect(page.getByRole('heading', { name: '공연을 찾을 수 없어요' })).toBeVisible();

	const published = await open();
	await page.goto(`/events/${published.show.id}/waiting`);
	await expect(page.getByRole('heading', { name: '지금은 줄에 없어요' })).toBeVisible();
});

test('목록을 불러오지 못하면 다시 불러올 수 있다', async ({ page, open }) => {
	const { show } = await open();
	await page.route('**/api/v1/events?*', (route) => route.fulfill({ status: 503 }), { times: 1 });
	await page.goto('/');
	await page.getByRole('button', { name: '다시 불러오기' }).click();
	await expect(page.getByRole('link', { name: show.title })).toBeVisible();
});
