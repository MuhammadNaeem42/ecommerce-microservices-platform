import { useEffect, useState } from 'react';
import Alert from '@mui/material/Alert';
import Snackbar from '@mui/material/Snackbar';

/** Text for screen readers only. */
export const srOnly = {
  border: 0, clip: 'rect(0 0 0 0)', height: 1, width: 1, margin: -1, overflow: 'hidden', padding: 0, position: 'absolute', whiteSpace: 'nowrap',
};

export function useDebounced(value, delay = 300) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), delay);
    return () => clearTimeout(t);
  }, [value, delay]);
  return debounced;
}

/** Short confirmation after an action ("Product saved"). */
export function useToast() {
  const [toast, setToast] = useState(null);
  const element = (
    <Snackbar open={Boolean(toast)} autoHideDuration={4000} onClose={() => setToast(null)}
      anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}>
      {toast ? <Alert severity={toast.severity ?? 'success'} variant="filled" onClose={() => setToast(null)}>{toast.message}</Alert> : undefined}
    </Snackbar>
  );
  return [element, (message, severity) => setToast({ message, severity })];
}
