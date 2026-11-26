import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import OwnerDashboard from './OwnerDashboard';

const api = vi.hoisted(() => ({ get: vi.fn() }));

vi.mock('../../services/apiClient', () => ({ default: { get: api.get } }));

// Charts need a laid-out container in a browser. The tests check the data the screen gives them, not the drawing.
vi.mock('recharts', () => {
  const Nothing = () => null;
  return {
    Bar: Nothing,
    BarChart: ({ children }) => <div>{children}</div>,
    Cell: Nothing,
    CartesianGrid: Nothing,
    Legend: Nothing,
    Line: Nothing,
    LineChart: ({ children }) => <div>{children}</div>,
    ResponsiveContainer: ({ children }) => <div>{children}</div>,
    Tooltip: Nothing,
    XAxis: Nothing,
    YAxis: Nothing,
  };
});

/** A response in the shape GET /api/dashboard returns. Figures are the NIT benchmark's, for one invoice and one payment. */
const fixture = {
  today: '2026-11-25',
  from: '2026-11-01',
  to: '2026-11-25',
  cards: {
    todaysOrders: { count: 3, value: 12000, awaitingApproval: 2 },
    sales: { invoiced: 7875, credited: 0, net: 7875 },
    outstanding: { total: 3875, overdue: 0, customersWithBalance: 1 },
    stockValue: { raw: 4300, packaging: 620 },
    finishedGoods: { units: 88, productsWithStock: 1, productsShort: 1 },
    todaysProduction: { runsOpen: 0, runsCompleted: 1, expectedOutput: 200, goodOutput: 188 },
    varianceAlerts: 1,
    lowStockAlerts: 0,
  },
  charts: {
    monthlySales: [{ month: '2026-11', invoiced: 7875, credited: 0, net: 7875 }],
    productSales: [{ sku: 'MUR-200', name: 'Murukku 200 g', quantity: 150, value: 7875 }],
    productionOutput: [{ month: '2026-11', expected: 200, good: 188 }],
    materialConsumption: [{ name: 'Flour', unit: 'kg', quantity: 40, cost: 1725 }],
    revenueVsCost: [{ month: '2026-11', revenue: 7500, productionCost: 5855 }],
    receivablesAgeing: [{ bucket: 'Not due', amount: 3875, invoices: 1 }],
  },
  alerts: {
    lowStock: { count: 0, items: [] },
    insufficientFinishedGoods: { count: 1, items: [{ sku: 'MUR-200', name: 'Murukku 200 g', unit: 'PKT', balance: 88, openDemand: 120 }] },
    yieldVariance: { count: 1, items: [{ runNo: 'RUN-1', runDate: '2026-11-25', sku: 'MUR-200', expectedOutput: 200, goodOutput: 188, yieldVariancePct: -6 }] },
    excessConsumption: { count: 1, items: [{ runNo: 'RUN-1', runDate: '2026-11-25', sku: 'MUR-200', material: 'Oil', unit: 'L', planned: 10, actual: 10.5, variancePct: 5 }] },
    pendingOrders: { count: 2, items: [{ orderNo: 'SO-1', customer: 'Distributor B', orderDate: '2026-11-25', value: 6300 }] },
    outstandingPayments: { count: 0, items: [] },
  },
};

describe('owner dashboard', () => {
  beforeEach(() => {
    api.get.mockReset();
    api.get.mockResolvedValue({ data: fixture });
  });

  // Testing Library only cleans up automatically when Vitest globals are on, so each test removes its own DOM.
  afterEach(() => cleanup());

  it('shows the cards with the figures the API returned', async () => {
    render(<OwnerDashboard />);
    expect(await screen.findByText('Sales in period')).toBeTruthy();
    expect(screen.getByText('₹7,875.00')).toBeTruthy();
    expect(screen.getByText('Total outstanding')).toBeTruthy();
    expect(screen.getByText('₹3,875.00')).toBeTruthy();
    expect(screen.getByText('88')).toBeTruthy();
  });

  it('shows each alert with its count and the item it names', async () => {
    render(<OwnerDashboard />);
    expect(await screen.findByText('Production yield variance')).toBeTruthy();
    expect(screen.getByText(/RUN-1 · MUR-200/)).toBeTruthy();
    expect(screen.getByText('Excess material consumption')).toBeTruthy();
    expect(screen.getByText(/SO-1 · Distributor B/)).toBeTruthy();
    expect(screen.getByText('No customer is past due.')).toBeTruthy();
  });

  it('asks the API for the period from the default month to today', async () => {
    render(<OwnerDashboard />);
    await screen.findByText('Sales in period');
    const [, options] = api.get.mock.calls[0];
    expect(api.get).toHaveBeenCalledWith('/dashboard', expect.any(Object));
    expect(options.params.from).toMatch(/^\d{4}-\d{2}-01$/);
    expect(options.params.to).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });

  it('refresh asks the API again', async () => {
    render(<OwnerDashboard />);
    await screen.findByText('Sales in period');
    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }));
    await waitFor(() => expect(api.get).toHaveBeenCalledTimes(2));
  });
});
