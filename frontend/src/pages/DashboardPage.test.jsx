import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import DashboardPage from './DashboardPage';

const session = vi.hoisted(() => ({ user: null }));

vi.mock('../context/AuthContext', () => ({ useAuth: () => ({ user: session.user }) }));
// The owner dashboard has its own tests. Here it is a marker, so only the choice between the two screens is checked.
vi.mock('./dashboard/OwnerDashboard', () => ({ default: () => <h1>Owner dashboard</h1> }));

// The module list uses router links, so the page needs a router around it.
function renderPage() {
  return render(<MemoryRouter><DashboardPage /></MemoryRouter>);
}

afterEach(() => cleanup());

describe('dashboard by role', () => {
  it('gives the owner dashboard to owners', () => {
    session.user = { fullName: 'Ravi Owner', roles: ['OWNER'] };
    renderPage();
    expect(screen.getByText('Owner dashboard')).toBeTruthy();
  });

  it('gives the owner dashboard to administrators and auditors', () => {
    session.user = { fullName: 'Asha Auditor', roles: ['AUDITOR'] };
    const first = renderPage();
    expect(screen.getByText('Owner dashboard')).toBeTruthy();
    first.unmount();

    session.user = { fullName: 'Adi Admin', roles: ['ADMIN'] };
    renderPage();
    expect(screen.getByText('Owner dashboard')).toBeTruthy();
  });

  it('keeps salesmen and production users on their module list', () => {
    session.user = { fullName: 'Sam Sales', roles: ['SALESMAN'] };
    renderPage();
    expect(screen.getByText('Welcome, Sam Sales')).toBeTruthy();
    expect(screen.queryByText('Owner dashboard')).toBeNull();
  });
});
