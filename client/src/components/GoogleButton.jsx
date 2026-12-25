import { useEffect, useRef, useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import { useGetAuthConfigQuery, useGoogleLoginMutation } from '../api/authApi';
import { errorMessage } from '../api/api';

let scriptPromise;
function loadGoogleScript() {
  if (window.google?.accounts?.id) return Promise.resolve();
  scriptPromise ??= new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = 'https://accounts.google.com/gsi/client';
    script.async = true;
    script.onload = resolve;
    script.onerror = () => {
      scriptPromise = undefined;
      reject(new Error('Google sign-in could not be loaded.'));
    };
    document.head.appendChild(script);
  });
  return scriptPromise;
}

/** "Continue with Google". Renders nothing when the server has no Google client id configured. */
export default function GoogleButton({ onSignedIn }) {
  const { data: config } = useGetAuthConfigQuery();
  const [googleLogin, { error }] = useGoogleLoginMutation();
  const container = useRef(null);
  const [loadError, setLoadError] = useState(null);
  const clientId = config?.googleClientId;

  useEffect(() => {
    if (!clientId) return undefined;
    let cancelled = false;
    loadGoogleScript()
      .then(() => {
        if (cancelled || !container.current) return;
        window.google.accounts.id.initialize({
          client_id: clientId,
          callback: async ({ credential }) => {
            const result = await googleLogin(credential);
            if (!result.error) onSignedIn?.();
          },
        });
        window.google.accounts.id.renderButton(container.current, {
          theme: 'outline', size: 'large', text: 'continue_with', shape: 'rectangular', width: 320,
        });
      })
      .catch((e) => !cancelled && setLoadError(e.message));
    return () => {
      cancelled = true;
    };
  }, [clientId, googleLogin, onSignedIn]);

  if (!clientId) return null;
  return (
    <Box>
      <Box ref={container} sx={{ minHeight: 44 }} />
      {(error || loadError) && (
        <Alert severity="error" sx={{ mt: 1.5 }}>{loadError ?? errorMessage(error)}</Alert>
      )}
    </Box>
  );
}
