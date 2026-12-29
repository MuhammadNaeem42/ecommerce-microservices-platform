import { useState } from 'react';
import { Link as RouterLink, Outlet, ScrollRestoration, useLocation } from 'react-router';
import Link from '@mui/material/Link';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Snackbar from '@mui/material/Snackbar';
import Container from '@mui/material/Container';
import Typography from '@mui/material/Typography';
import Header from './Header';
import { useGetPaymentConfigQuery } from '../../api/paymentApi';
import { STORE_NAME } from '../../config';

/** What the store actually accepts, from the payment service's settings. */
function paymentNote(config) {
  if (!config) return '';
  const card = config.enabled;
  const cash = config.cashOnDelivery?.enabled;
  if (card && cash) return ' Pay by card (processed securely by Stripe) or in cash on delivery.';
  if (card) return ' Card payments are processed securely by Stripe.';
  if (cash) return ' Pay in cash on delivery.';
  return '';
}

/** A one-off message a page passes along when it navigates here: navigate(to, { state: { notice } }). */
function RouteNotice() {
  const location = useLocation();
  const [closedFor, setClosedFor] = useState(null);
  const notice = typeof location.state?.notice === 'string' ? location.state.notice : '';
  const close = (_event, reason) => { if (reason !== 'clickaway') setClosedFor(location.key); };
  return (
    <Snackbar open={Boolean(notice) && closedFor !== location.key} autoHideDuration={6000} onClose={close}
      anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}>
      <Alert severity="success" variant="filled" onClose={close} sx={{ width: '100%' }}>{notice}</Alert>
    </Snackbar>
  );
}

export default function StoreLayout() {
  const { data: config } = useGetPaymentConfigQuery();
  return (
    <Box sx={{ minHeight: '100vh', display: 'flex', flexDirection: 'column' }}>
      <Header />
      <Box component="main" sx={{ flex: 1 }}>
        <Outlet />
      </Box>
      <Box component="footer" sx={{ borderTop: 1, borderColor: 'divider', bgcolor: 'background.paper', mt: 8 }}>
        <Container maxWidth="xl" sx={{ py: 4, display: 'flex', flexWrap: 'wrap', gap: 2, justifyContent: 'space-between' }}>
          <Typography variant="body2" sx={{ color: 'text.secondary' }}>
            © {new Date().getFullYear()} {STORE_NAME}.{paymentNote(config)}
          </Typography>
          <Box sx={{ display: 'flex', gap: 3, flexWrap: 'wrap' }}>
            <Link component={RouterLink} to="/sell" variant="body2">Sell on {STORE_NAME}</Link>
            <Link component={RouterLink} to="/track-order" variant="body2">Track an order</Link>
          </Box>
        </Container>
      </Box>
      <RouteNotice />
      <ScrollRestoration />
    </Box>
  );
}
