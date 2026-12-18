import { useQuery } from '@tanstack/react-query';
import { api, ApiError } from './client';
import type { Page } from './core';
import type * as Model from './reportModels';
import { syncPermissions, useAuthStore } from '../stores/authStore';

interface ReportResponses {
  '/dashboard': Model.DashboardReport;
  '/dashboard/player': Model.PlayerDashboardReport;
  '/reports/revenue': Model.RevenueSummary;
  '/reports/revenue/trend': Model.RevenueTrendReport;
  '/reports/revenue/by-payment-method': Model.PaymentReport;
  '/reports/revenue/by-category': Model.CategoryRevenueReport;
  '/reports/payments': Model.PaymentReport;
  '/reports/shifts': Model.ShiftReportResponse;
  '/reports/products': Model.ProductSalesReportResponse;
  '/reports/products/top-selling': Model.ProductSalesRow[];
  '/reports/inventory': Model.InventoryReport;
  '/reports/inventory/movements': Page<Model.InventoryMovementRow>;
  '/reports/tournaments': Model.TournamentReport;
  '/reports/tournaments/participants': Page<Model.TournamentParticipantReportRow>;
  '/reports/players': Model.PlayerReport;
  '/reports/points': Model.PointReport;
}
export type ReportPath = keyof ReportResponses;
export type ExportPath = '/reports/revenue/export' | '/reports/shifts/export' | '/reports/products/export' | '/reports/inventory/export';
export type Filters = Record<string, string>;

export function reportUrl(path: ReportPath | ExportPath, filters: Filters) {
  const params = new URLSearchParams(Object.entries(filters).filter(([, value]) => value !== ''));
  return params.size ? path + '?' + params : path;
}

export function useReportAccess() {
  return useAuthStore(state => !!state.currentUser && state.currentUser.role !== 'PLAYER' && state.permissions.includes('REPORT_VIEW'));
}

export function useReport<P extends ReportPath>(path: P, filters: Filters = {}, enabled = true) {
  const currentUser = useAuthStore(state => state.currentUser);
  const canView = useReportAccess();
  const allowed = path === '/dashboard/player' ? currentUser?.role === 'PLAYER' : canView;
  const query = useQuery({
    queryKey: ['reports', currentUser?.id, path, filters],
    enabled: enabled && allowed,
    staleTime: 30_000,
    refetchOnMount: 'always',
    refetchOnWindowFocus: 'always',
    queryFn: async ({ signal }) => {
      try {
        return await api<ReportResponses[P]>(reportUrl(path, filters), { signal });
      } catch (error) {
        if (error instanceof ApiError && error.status === 403) {
          void syncPermissions().catch(() => {});
        }
        throw error;
      }
    },
  });
  return { ...query, data: enabled && allowed && query.isSuccess ? query.data : undefined };
}

export type ReportQuery = {
  error: Error | null;
  fetchStatus: 'fetching' | 'paused' | 'idle';
  isFetching: boolean;
  isPending: boolean;
  refetch: () => unknown;
};

export function reportError(error: Error) {
  if (!(error instanceof ApiError)) return 'Không thể tải dữ liệu. Vui lòng thử lại.';
  if (error.status === 403) return 'Bạn không có quyền truy cập dữ liệu này.';
  if (error.status === 401) return 'Phiên đăng nhập đã hết hạn.';
  if (!error.status || error.status < 500) return error.message;
  return 'Máy chủ chưa thể xử lý yêu cầu. Mã yêu cầu ' + error.requestId;
}
