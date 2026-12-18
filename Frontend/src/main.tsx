import { QueryClientProvider } from '@tanstack/react-query'
import { queryClient, ApiError } from './api/client'
import { restoreSession } from './stores/authStore'
import { toast } from 'sonner'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App'

void restoreSession().catch(error => {
  if (!(error instanceof ApiError && error.status === 401)) toast.error(String(error));
});
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}><App /></QueryClientProvider>
  </StrictMode>,
)
