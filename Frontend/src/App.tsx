import { syncPermissions } from './stores/authStore';
import React from 'react';
import { BrowserRouter } from 'react-router-dom';
import { AppRoutes } from './routes/AppRoutes';
import { ErrorBoundary } from './components/ui/ErrorBoundary';
import { Toaster } from 'sonner';
import { useTheme } from './utils/theme';

export default function App() {
  const { theme } = useTheme();
  React.useEffect(() => {
    const check = () => { if (!document.hidden) void syncPermissions().catch(() => {}); };
    const timer = window.setInterval(check, 15000);
    window.addEventListener('focus', check);
    return () => { window.clearInterval(timer); window.removeEventListener('focus', check); };
  }, []);
  return (
    <ErrorBoundary>
      <BrowserRouter>
        <AppRoutes />
        <Toaster
          position="top-right"
          gap={8}
          offset={16}
          theme={theme}
          toastOptions={{
            style: {
              background: 'var(--color-card)',
              border: '1px solid var(--color-border)',
              color: 'var(--color-foreground)',
              padding: '12px 14px',
              fontSize: '13px',
              lineHeight: '1.5',
            },
          }}
        />
      </BrowserRouter>
    </ErrorBoundary>
  );
}
