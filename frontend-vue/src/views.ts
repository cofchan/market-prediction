export const views = [
  { path: '/', title: 'Market overview', message: 'Historical prices will appear after market observations are ingested.' },
  { path: '/forecast', title: 'Forecast', message: 'Forecasts become available after a model passes chronological evaluation and Java inference validation.' },
  { path: '/backtests', title: 'Backtesting', message: 'Benchmark comparisons will appear after the first walk-forward evaluation.' },
  { path: '/risk', title: 'Risk', message: 'Risk estimates require validated return or drawdown models.' },
  { path: '/status', title: 'Data and models', message: 'Market ingestion and model activation are pending.' },
] as const
