import { Link as RouterLink, Navigate, useLocation } from 'react-router';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Typography from '@mui/material/Typography';
import { selectUser } from '../app/authSlice';
import OrderSummary from '../components/OrderSummary';
import { money } from '../utils/format';

export default function OrderConfirmationPage() {
  const { state } = useLocation();
  const user = useSelector(selectUser);
  if (!state?.orderId) return <Navigate to="/" replace />;
  const { order, orderId } = state;
  const cancelled = order?.fulfillmentStatus === 'CANCELLED';
  const cash = order?.paymentMethod === 'CASH_ON_DELIVERY';

  return (
    <Container maxWidth="md" sx={{ pt: { xs: 4, md: 6 } }}>
      <Typography variant="h1" sx={{ fontSize: { xs: '2rem', md: '2.5rem' } }}>
        {cancelled ? `Order #${orderId} was cancelled` : `Thank you, order #${orderId} is in`}
      </Typography>
      <Typography sx={{ mt: 1, mb: 4, color: 'text.secondary' }}>
        {cancelled && cash && 'Nothing is due for this order.'}
        {cancelled && !cash && 'Your payment has been refunded in full. It can take 5 to 10 business days to appear on your statement.'}
        {!cancelled && cash && `Pay ${money(order.total, order.currency)} in cash when it arrives.${user ? ' You can follow the order in My orders.' : ''}`}
        {!cancelled && !cash && `A receipt from Stripe is on its way to ${order?.email ?? 'your email'}.`}
        {!cancelled && !user && ' Follow it any time with the order number and the email you ordered with.'}
      </Typography>
      {order ? (
        <OrderSummary order={order} />
      ) : (
        <Alert severity="info">
          Your payment went through. The order details are still being confirmed; {user ? 'check My orders in a minute.' : 'your receipt email has them.'}
        </Alert>
      )}
      <Box sx={{ display: 'flex', gap: 1.5, mt: 5, flexWrap: 'wrap' }}>
        {user
          ? <Button variant="outlined" component={RouterLink} to="/orders">My orders</Button>
          : !cancelled && <Button variant="outlined" component={RouterLink} to={`/track-order?order=${orderId}`}>Track this order</Button>}
        <Button variant="contained" component={RouterLink} to="/products">Keep shopping</Button>
      </Box>
    </Container>
  );
}
