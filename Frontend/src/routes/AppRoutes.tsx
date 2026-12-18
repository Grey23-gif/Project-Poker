import React from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { AppLayout } from '../components/layout/AppLayout';
import { ProtectedRoute } from '../features/auth/ProtectedRoute';
import { useAuthStore } from '../stores/authStore';

// Features
import { LoginPage } from '../features/auth/LoginPage';
const ProfilePage = React.lazy(() => import('../features/auth/ProfilePage').then(module => ({ default: module.ProfilePage })));
const AdminDashboard = React.lazy(() => import('../features/dashboard/AdminDashboard').then(module => ({ default: module.AdminDashboard })));
const PlayerDashboard = React.lazy(() => import('../features/dashboard/PlayerDashboard').then(module => ({ default: module.PlayerDashboard })));
const CafePosPage = React.lazy(() => import('../features/pos/CafePosPage').then(module => ({ default: module.CafePosPage })));
const TourListPage = React.lazy(() => import('../features/poker-tours/TourListPage').then(module => ({ default: module.TourListPage })));
const TournamentClockPage = React.lazy(() => import('../features/poker-tours/TournamentClockPage').then(module => ({ default: module.TournamentClockPage })));
const BlindStructurePage = React.lazy(() => import('../features/poker-tours/BlindStructurePage').then(module => ({ default: module.BlindStructurePage })));
const PointsManagementPage = React.lazy(() => import('../features/player-points/PointsManagementPage').then(module => ({ default: module.PointsManagementPage })));
const LeaderboardView = React.lazy(() => import('../features/player-points/LeaderboardView').then(module => ({ default: module.LeaderboardView })));
const AccountListPage = React.lazy(() => import('../features/accounts/AccountListPage').then(module => ({ default: module.AccountListPage })));
const RoleMatrixPage = React.lazy(() => import('../features/permissions/RoleMatrixPage').then(module => ({ default: module.RoleMatrixPage })));
const ShiftListPage = React.lazy(() => import('../features/shifts/ShiftListPage').then(module => ({ default: module.ShiftListPage })));
const ActiveShiftPage = React.lazy(() => import('../features/shifts/ActiveShiftPage').then(module => ({ default: module.ActiveShiftPage })));
const RevenueReportPage = React.lazy(() => import('../features/reports/RevenueReportPage').then(module => ({ default: module.RevenueReportPage })));

export const AppRoutes: React.FC = () => {
  const role = useAuthStore(state => state.currentUser?.role);

  return (
    <Routes>
      {/* Public Login Route */}
      <Route path="/login" element={<LoginPage />} />

      {/* Protected App Routes */}
      <Route
        path="/"
        element={
          <ProtectedRoute>
            <AppLayout />
          </ProtectedRoute>
        }
      >
        {/* Dashboard Home - Role-based default */}
        <Route
          index
          element={
            role === 'PLAYER' ? (
              <PlayerDashboard />
            ) : (
              <AdminDashboard />
            )
          }
        />

        {/* Player Portal */}
        <Route path="player/portal" element={<ProtectedRoute allowedRoles={['PLAYER']}><PlayerDashboard /></ProtectedRoute>} />

        {/* Module 4: Cafe POS */}
        <Route
          path="pos"
          element={
            <ProtectedRoute requiredPermission="POS_ORDER">
              <CafePosPage />
            </ProtectedRoute>
          }
        />

        {/* Module 6: Poker Tour & Clock */}
        <Route path="tours" element={<ProtectedRoute requiredPermission="TOUR_VIEW"><TourListPage /></ProtectedRoute>} />
        <Route path="tours/clock" element={<ProtectedRoute requiredPermission="TOUR_VIEW"><TournamentClockPage /></ProtectedRoute>} />
        <Route path="tours/clock/:id" element={<ProtectedRoute requiredPermission="TOUR_VIEW"><TournamentClockPage /></ProtectedRoute>} />
        <Route
          path="tours/blind-structures"
          element={
            <ProtectedRoute requiredPermission="TOUR_MANAGE">
              <BlindStructurePage />
            </ProtectedRoute>
          }
        />

        {/* Module 5: Player Points & Leaderboard */}
        <Route path="points" element={<ProtectedRoute requiredPermission="POINT_VIEW"><PointsManagementPage /></ProtectedRoute>} />
        <Route path="leaderboard" element={<LeaderboardView />} />

        {/* Module 3: Account Management */}
        <Route
          path="accounts"
          element={
            <ProtectedRoute requiredPermission="ACCOUNT_VIEW">
              <AccountListPage />
            </ProtectedRoute>
          }
        />

        {/* Module 2: Role & Permission Management */}
        <Route
          path="permissions"
          element={
            <ProtectedRoute allowedRoles={['ADMIN']}>
              <RoleMatrixPage />
            </ProtectedRoute>
          }
        />

        {/* Module 7: Shift Management */}
        <Route
          path="shifts"
          element={
            <ProtectedRoute requiredPermission="SHIFT_VIEW">
              <ShiftListPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="shifts/active"
          element={
            <ProtectedRoute requiredPermission="SHIFT_VIEW">
              <ActiveShiftPage />
            </ProtectedRoute>
          }
        />

        {/* Module 8: Revenue Reporting */}
        <Route
          path="reports"
          element={
            <ProtectedRoute allowedRoles={['ADMIN', 'CASHIER']} requiredPermission="REPORT_VIEW">
              <RevenueReportPage />
            </ProtectedRoute>
          }
        />

        {/* Module 1: Profile & Password */}
        <Route path="profile" element={<ProfilePage />} />
      </Route>

      {/* Fallback */}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
};

