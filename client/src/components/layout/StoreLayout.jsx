import { Outlet, ScrollRestoration } from 'react-router';
import Box from '@mui/material/Box';
import Container from '@mui/material/Container';
import Typography from '@mui/material/Typography';
import Header from './Header';
import { STORE_NAME } from '../../config';

export default function StoreLayout() {
  return (
    <Box sx={{ minHeight: '100vh', display: 'flex', flexDirection: 'column' }}>
      <Header />
      <Box component="main" sx={{ flex: 1 }}>
        <Outlet />
      </Box>
      <Box component="footer" sx={{ borderTop: 1, borderColor: 'divider', bgcolor: 'background.paper', mt: 8 }}>
        <Container maxWidth="xl" sx={{ py: 4 }}>
          <Typography variant="body2" sx={{ color: 'text.secondary' }}>
            © {new Date().getFullYear()} {STORE_NAME}. Card payments are processed securely by Stripe.
          </Typography>
        </Container>
      </Box>
      <ScrollRestoration />
    </Box>
  );
}
