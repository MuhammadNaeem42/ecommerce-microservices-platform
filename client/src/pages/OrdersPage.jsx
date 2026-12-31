import { Link as RouterLink, useParams } from 'react-router';
import Accordion from '@mui/material/Accordion';
import AccordionDetails from '@mui/material/AccordionDetails';
import AccordionSummary from '@mui/material/AccordionSummary';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Link from '@mui/material/Link';
import Rating from '@mui/material/Rating';
import Skeleton from '@mui/material/Skeleton';
import Typography from '@mui/material/Typography';
import ExpandMore from '@mui/icons-material/ExpandMore';
import ReceiptLongOutlined from '@mui/icons-material/ReceiptLongOutlined';
import { useGetMyOrderQuery, useGetMyOrdersQuery } from '../api/paymentApi';
import { useGetMyReviewsQuery } from '../api/reviewsApi';
import { errorMessage } from '../api/api';
import CancelOrderButton from '../components/CancelOrderButton';
import EmptyState from '../components/EmptyState';
import OrderReturns from '../components/OrderReturns';
import OrderSummary from '../components/OrderSummary';
import { FulfillmentChip } from '../components/StatusChip';
import { money, shortDate } from '../utils/format';

/** Products of the order that reached the customer: they can review those. */
function deliveredProductIds(order) {
  const items = order.packages?.length
    ? order.packages.filter((p) => p.status === 'DELIVERED').flatMap((p) => p.items)
    : order.fulfillmentStatus === 'DELIVERED' ? order.items : [];
  return [...new Set(items.map((i) => i.productId))].sort((a, b) => a - b);
}

/** Under a delivered item: write a review, or see and change the one written. */
function ReviewAction({ productId, review }) {
  const to = `/products/${productId}?review=1#reviews`;
  if (review?.hidden) {
    return <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.75 }}>Your review was taken down by the store.</Typography>;
  }
  if (review) {
    return (
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mt: 0.75, flexWrap: 'wrap' }}>
        <Rating value={review.rating} readOnly size="small" aria-label={`Your review: ${review.rating} out of 5`} />
        <Link component={RouterLink} to={to} variant="body2">Edit your review</Link>
      </Box>
    );
  }
  return <Button component={RouterLink} to={to} size="small" variant="outlined" sx={{ mt: 1 }}>Write a review</Button>;
}

/** The order's summary, with "Write a review" (or the stars given) under each delivered item. */
function ReviewableOrderSummary({ order }) {
  const delivered = deliveredProductIds(order);
  const { data: reviews } = useGetMyReviewsQuery(delivered, { skip: delivered.length === 0 });
  return (
    <OrderSummary order={order}
      itemAction={(item, isDelivered) => isDelivered && reviews && (
        <ReviewAction productId={item.productId} review={reviews.find((r) => r.productId === item.productId)} />
      )} />
  );
}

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
          <ReviewableOrderSummary order={order} />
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
        <Accordion key={o.orderId} variant="outlined" disableGutters sx={{ mb: 1, '&::before': { display: 'none' } }}
          slotProps={{ transition: { unmountOnExit: true } }}>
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
            <ReviewableOrderSummary order={o} />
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
