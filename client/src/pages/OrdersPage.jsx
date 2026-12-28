import { Link as RouterLink, useParams } from 'react-router';
import Accordion from '@mui/material/Accordion';
import AccordionDetails from '@mui/material/AccordionDetails';
import AccordionSummary from '@mui/material/AccordionSummary';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Skeleton from '@mui/material/Skeleton';
import Typography from '@mui/material/Typography';
import ExpandMore from '@mui/icons-material/ExpandMore';
import ReceiptLongOutlined from '@mui/icons-material/ReceiptLongOutlined';
import { useGetMyOrderQuery, useGetMyOrdersQuery } from '../api/paymentApi';
import { errorMessage } from '../api/api';
import CancelOrderButton from '../components/CancelOrderButton';
import EmptyState from '../components/EmptyState';
import OrderReturns from '../components/OrderReturns';
import OrderSummary from '../components/OrderSummary';
import { FulfillmentChip } from '../components/StatusChip';
import { money, shortDate } from '../utils/format';

export function OrderDetailPage() {
  const { id } = useParams();
  const { data: order, isLoading, error } = useGetMyOrderQuery(id);
  return (
    <Container maxWidth="md" sx={{ pt: { xs: 3, md: 5 } }}>
      <Button component={RouterLink} to="/orders" sx={{ mb: 2, ml: -1 }}>All orders</Button>
      {isLoading && <Skeleton variant="rectangular" height={300} />}
      {error && <Alert severity="error">{error.status === 404 ? 'Order not found.' : errorMessage(error)}</Alert>}
      {order && (
        <>
          <Typography variant="h1" sx={{ mb: 0.5, fontSize: { xs: '2rem', md: '2.5rem' } }}>Order #{order.orderId}</Typography>
          <Typography sx={{ color: 'text.secondary', mb: 3 }}>Placed {shortDate(order.createdAt)}</Typography>
          <OrderSummary order={order} />
          {order.cancellable && <Box sx={{ mt: 4 }}><CancelOrderButton order={order} /></Box>}
          <OrderReturns order={order} />
        </>
      )}
    </Container>
  );
}

export default function OrdersPage() {
  const { data: orders, isLoading, error } = useGetMyOrdersQuery();

  return (
    <Container maxWidth="md" sx={{ pt: { xs: 3, md: 5 } }}>
      <Typography variant="h1" sx={{ mb: 3, fontSize: { xs: '2rem', md: '2.5rem' } }}>My orders</Typography>
      {isLoading && [0, 1, 2].map((i) => <Skeleton key={i} variant="rectangular" height={72} sx={{ mb: 1 }} />)}
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {orders?.length === 0 && (
        <EmptyState icon={<ReceiptLongOutlined />} title="No orders yet"
          action={<Button variant="contained" component={RouterLink} to="/products">Browse products</Button>}>
          Orders you place while signed in appear here.
        </EmptyState>
      )}
      {orders?.map((o) => (
        <Accordion key={o.orderId} variant="outlined" disableGutters sx={{ mb: 1, '&::before': { display: 'none' } }}>
          <AccordionSummary expandIcon={<ExpandMore />}>
            <Box sx={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: { xs: 1, sm: 3 }, width: '100%', pr: 1 }}>
              <Typography sx={{ fontWeight: 700, minWidth: 90 }}>#{o.orderId}</Typography>
              <Typography sx={{ color: 'text.secondary', minWidth: 110 }}>{shortDate(o.createdAt)}</Typography>
              <Typography sx={{ minWidth: 90 }}>{money(o.total, o.currency)}</Typography>
              <Box sx={{ ml: { sm: 'auto' } }}>
                {o.paymentFailed ? <Typography variant="body2" sx={{ color: 'error.main', fontWeight: 600 }}>Payment failed</Typography>
                  : <FulfillmentChip status={o.fulfillmentStatus} />}
              </Box>
            </Box>
          </AccordionSummary>
          <AccordionDetails>
            <OrderSummary order={o} />
            {(o.cancellable || o.fulfillmentStatus === 'DELIVERED') && (
              <Box sx={{ mt: 3, display: 'flex', gap: 1, flexWrap: 'wrap' }}>
                {o.cancellable && <CancelOrderButton order={o} />}
                {o.fulfillmentStatus === 'DELIVERED' && (
                  <Button variant="outlined" component={RouterLink} to={`/orders/${o.orderId}`}>Returns</Button>
                )}
              </Box>
            )}
          </AccordionDetails>
        </Accordion>
      ))}
    </Container>
  );
}
