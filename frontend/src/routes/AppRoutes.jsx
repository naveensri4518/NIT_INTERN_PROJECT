import { Navigate, Route, Routes } from 'react-router-dom';
import AppShell from '../layouts/AppShell';
import ProtectedRoute from './ProtectedRoute';
import LoginPage from '../pages/auth/LoginPage';
import RegisterPage from '../pages/auth/RegisterPage';
import ForbiddenPage from '../pages/common/ForbiddenPage';
import NotFoundPage from '../pages/common/NotFoundPage';
import DashboardPage from '../pages/DashboardPage';
import AuditTrailPage from '../pages/audit/AuditTrailPage';
import ReportsPage from '../pages/reports/ReportsPage';
import InvoicesPage from '../pages/invoices/InvoicesPage';
import PaymentsPage from '../pages/payments/PaymentsPage';
import ReceivablesPage from '../pages/receivables/ReceivablesPage';
import CostingPage from '../pages/costing/CostingPage';
import CreateOrderPage from '../pages/salesman/CreateOrderPage';
import UsersPage from '../pages/admin/UsersPage';
import MasterCrudPage from '../pages/masters/MasterCrudPage';
import StockSummaryPage from '../pages/inventory/StockSummaryPage';
import StockLedgerPage from '../pages/inventory/StockLedgerPage';
import PurchasesPage from '../pages/inventory/PurchasesPage';
import ProductionRunsPage from '../pages/inventory/ProductionRunsPage';
import DispatchesPage from '../pages/inventory/DispatchesPage';
import StockOperationsPage from '../pages/inventory/StockOperationsPage';
import ProductionReportPage from '../pages/inventory/ProductionReportPage';
import { NAV_ITEMS } from '../config/navigation';
import { MASTER_MODULES } from '../config/masterModules';
import IncomingOrdersPage from '../pages/sales/IncomingOrdersPage';
import MyOrdersPage from '../pages/sales/MyOrdersPage';
import CustomerSalesPage from '../pages/sales/CustomerSalesPage';

// Component for each navigation path. The role rules for each path come from NAV_ITEMS.
const PAGE_FOR_PATH = {
  '/dashboard': <DashboardPage />,
  '/sales/new-order': <CreateOrderPage />,
  '/sales/my-orders': <MyOrdersPage />,
  '/sales/customer-sales': <CustomerSalesPage />,
  '/orders': <IncomingOrdersPage />,
  '/invoices': <InvoicesPage />,
  '/payments': <PaymentsPage />,
  '/receivables': <ReceivablesPage />,
  '/costing': <CostingPage />,
  '/inventory/balances': <StockSummaryPage />,
  '/inventory/ledger': <StockLedgerPage />,
  '/inventory/purchases': <PurchasesPage />,
  '/inventory/production': <ProductionRunsPage />,
  '/inventory/production-report': <ProductionReportPage />,
  '/inventory/dispatches': <DispatchesPage />,
  '/inventory/operations': <StockOperationsPage />,
  '/admin/users': <UsersPage />,
  '/audit': <AuditTrailPage />,
  '/reports': <ReportsPage />,
  ...Object.fromEntries(MASTER_MODULES.map((module) => [module.path, <MasterCrudPage module={module} />])),
};

export default function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route path="/forbidden" element={<ForbiddenPage />} />

      <Route element={<ProtectedRoute><AppShell /></ProtectedRoute>}>
        <Route path="/" element={<Navigate to="/dashboard" replace />} />
        {NAV_ITEMS.map((item) => (
          <Route
            key={item.path}
            path={item.path}
            element={<ProtectedRoute roles={item.roles}>{PAGE_FOR_PATH[item.path]}</ProtectedRoute>}
          />
        ))}
      </Route>

      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  );
}
