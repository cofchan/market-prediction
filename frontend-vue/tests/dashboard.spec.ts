import { expect, test } from '@playwright/test'

test('selects an index and horizon and shows forecast availability', async ({ page }) => {
  await page.route('**/sources', route => route.fulfill({ json: [] }))
  await page.route('**/api/v1/markets', route => route.fulfill({
    json: [
      { symbol: '^GSPC', name: 'S&P 500', exchangeTimezone: 'America/New_York' },
      { symbol: '^NDX', name: 'Nasdaq 100', exchangeTimezone: 'America/New_York' },
    ],
  }))
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Market overview' })).toBeVisible()
  await page.getByRole('combobox', { name: /^Index/ }).selectOption('^NDX')
  await page.getByLabel('Forecast horizon').selectOption('63')
  await page.getByRole('link', { name: 'Forecast', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Nasdaq 100' })).toBeVisible()
  await expect(page.getByLabel('Forecast horizon')).toHaveValue('63')
  await expect(page.getByText('Awaiting data')).toBeVisible()
})

test('recovers from a failed market catalog request', async ({ page }) => {
  await page.route('**/api/v1/markets', route => route.fulfill({ status: 503 }), { times: 1 })
  await page.goto('/')
  await expect(page.getByRole('alert')).toBeVisible()
  await page.route('**/api/v1/markets', route => route.fulfill({ json: [] }))
  await page.getByRole('button', { name: 'Retry' }).click()
  await expect(page.getByRole('status')).toHaveText('No supported indices are available.')
})

test('plots stored closes and explains an empty source catalog after changing index', async ({ page }) => {
  await page.route('**/api/v1/markets', route => route.fulfill({
    json: [
      { symbol: '^GSPC', name: 'S&P 500', exchangeTimezone: 'America/New_York' },
      { symbol: '^NDX', name: 'Nasdaq 100', exchangeTimezone: 'America/New_York' },
    ],
  }))
  await page.route('**/sources', route => route.fulfill({
    json: route.request().url().includes('GSPC') ? ['synthetic-test'] : [],
  }))
  await page.route('**/history?source=synthetic-test', route => route.fulfill({
    json: [{
      symbol: '^GSPC', source: 'synthetic-test', observedAt: '2000-01-04T21:00:00Z',
      availableAt: '2000-01-04T21:05:00Z', revision: 'first', close: 100.5,
    }],
  }))
  await page.goto('/')
  await expect(page.getByRole('img', { name: 'Historical index closes' })).toBeVisible()
  await expect(page.locator('canvas')).toBeVisible()
  await expect(page.getByText('100.5', { exact: true })).toBeVisible()
  await page.getByRole('combobox', { name: /^Index/ }).selectOption('^NDX')
  await expect(page.getByRole('status')).toHaveText('No historical closes have been imported for this index.')
  await expect(page.locator('canvas')).toHaveCount(0)
})

test('shows stale provider data and recovers after a status request fails', async ({ page }) => {
  await page.route('**/api/v1/markets', route => route.fulfill({
    json: [{ symbol: '^GSPC', name: 'S&P 500', exchangeTimezone: 'America/New_York' }],
  }))
  await page.route('**/api/v1/data/status', route => route.fulfill({ status: 503 }), { times: 1 })
  await page.goto('/status')
  await expect(page.getByRole('alert')).toHaveText('Provider status is temporarily unavailable.')
  await page.route('**/api/v1/data/status', route => route.fulfill({
    json: [
      { provider: 'fred', series: 'SP500', state: 'STALE', latestDate: '2024-02-01' },
      { provider: 'alfred', series: 'VIXCLS', state: 'ERROR', lastSuccessAt: '2024-02-01T20:00:00Z' },
      { provider: 'alfred', series: 'UNRATE', state: 'DISABLED' },
    ],
  }))
  await page.getByRole('button', { name: 'Retry' }).click()
  await expect(page.getByText('FRED · Stale')).toBeVisible()
  await expect(page.getByText('ALFRED · Refresh failed')).toBeVisible()
  await expect(page.getByText('ALFRED · Disabled')).toBeVisible()
  await expect(page.getByText('Last successful refresh')).toBeVisible()
})
