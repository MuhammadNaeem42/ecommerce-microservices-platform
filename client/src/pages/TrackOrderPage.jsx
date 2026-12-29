import { useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Container from '@mui/material/Container';
import Link from '@mui/material/Link';
import Paper from '@mui/material/Paper';
import Step from '@mui/material/Step';
import StepLabel from '@mui/material/StepLabel';
import Stepper from '@mui/material/Stepper';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { useTrackOrderMutation } from '../api/paymentApi';
import { errorMessage, fieldErrors } from '../api/api';
import { selectUser } from '../app/authSlice';
import OrderPackages from '../components/OrderPackages';
import { showsPackages } from '../utils/packages';
import ProductImage from '../components/ProductImage';
import { dateTime, money, shortDate } from '../utils/format';

/** Where the order is: placed, shipped, delivered; or why it is not on its way. */
function Progress({ order }) {
  if (order.fulfillmentStatus === 'CANCELLED') {
    const refunded = Number(order.refunded);
    return (
      <Alert severity="info">
        Cancelled{order.cancelledAt ? ` on ${shortDate(order.cancelledAt)}` : ''}.{order.cancelReason ? ` Reason: ${order.cancelReason}.` : ''}
        {refunded > 0 ? ` ${money(refunded, order.currency)} was refunded to your card.` : ' Nothing is due.'}
      </Alert>
    );
  }
  if (order.paymentStatus === 'PAYMENT_FAILED') {
    return <Alert severity="warning">The payment didn't go through, so this order wasn't placed. Nothing was charged.</Alert>;
  }
  if (order.paymentStatus === 'PENDING_PAYMENT') {
    return <Alert severity="info">We're waiting for the payment to be confirmed. If you've paid, check again in a minute.</Alert>;
  }
  const step = order.fulfillmentStatus === 'DELIVERED' ? 3 : order.fulfillmentStatus === 'SHIPPED' ? 2 : 1;
  const tracking = [order.carrier, order.trackingNumber].filter(Boolean).join(' ');
  return (
    <>
      <Stepper activeStep={step} alternativeLabel sx={{ my: 1 }}>
        <Step><StepLabel optional={<Typography variant="caption">{shortDate(order.createdAt)}</Typography>}>Ordered</StepLabel></Step>
        <Step>
          <StepLabel optional={order.shippedAt && <Typography variant="caption">{shortDate(order.shippedAt)}</Typography>}>
            {step < 2 ? 'Being prepared' : 'Shipped'}
          </StepLabel>
        </Step>
        <Step>
          <StepLabel optional={order.deliveredAt && <Typography variant="caption">{shortDate(order.deliveredAt)}</Typography>}>Delivered</StepLabel>
        </Step>
      </Stepper>
      {tracking && step === 2 && !showsPackages(order) && <Typography sx={{ mt: 2 }}>Tracking number: <strong>{tracking}</strong></Typography>}
    </>
  );
}

function TrackedItem({ item }) {
  return (
    <Box component="li" sx={{ display: 'flex', gap: 1.5, alignItems: 'center', py: 0.75 }}>
      <Box sx={{ width: 56, flexShrink: 0 }}><ProductImage src={item.imageUrl} alt="" ratio="1 / 1" sx={{ borderRadius: 0.5 }} /></Box>
      <Box>
        <Typography sx={{ fontWeight: 600 }}>{item.productName}</Typography>
        <Typography variant="body2" sx={{ color: 'text.secondary' }}>
          {[item.option, `Qty ${item.quantity}`].filter(Boolean).join(', ')}
        </Typography>
      </Box>
    </Box>
  );
}

function TrackedOrder({ order, user }) {
  const cashDue = order.paymentStatus === 'CASH_DUE' && order.fulfillmentStatus !== 'CANCELLED';
  const refunded = Number(order.refunded);
  const place = [order.city, order.stateCode].filter(Boolean).join(', ');
  return (
    <Paper variant="outlined" component="section" aria-labelledby="tracked-heading" sx={{ p: { xs: 2, sm: 3 }, mt: 4 }}>
      <Typography id="tracked-heading" variant="h3" component="h2">Order #{order.orderId}</Typography>
      <Typography sx={{ color: 'text.secondary', mb: 2 }}>Placed {dateTime(order.createdAt)}</Typography>
      <Progress order={order} />

      {showsPackages(order) ? (
        <Box sx={{ mt: 3 }}>
          <OrderPackages order={order} renderItem={(item, i) => <TrackedItem key={i} item={item} />} />
        </Box>
      ) : (
        <Box component="ul" sx={{ display: 'grid', gap: 1.5, mt: 3, mb: 0, p: 0, listStyle: 'none' }}>
          {order.items.map((item, i) => <TrackedItem key={i} item={item} />)}
        </Box>
      )}

      <Box component="dl" sx={{ display: 'grid', gridTemplateColumns: 'max-content 1fr', columnGap: 3, rowGap: 0.75, mt: 3, mb: 0,
        '& dt': { color: 'text.secondary' }, '& dd': { m: 0 } }}>
        <dt>Total</dt>
        <dd>
          {money(order.total, order.currency)}
          {cashDue && `, paid in cash when it arrives`}
          {refunded > 0 && order.fulfillmentStatus !== 'CANCELLED' && ` (${money(refunded, order.currency)} refunded)`}
        </dd>
        {place && <><dt>Delivering to</dt><dd>{place}</dd></>}
        {order.deliveryType && <><dt>Delivery</dt><dd>{order.deliveryType}</dd></>}
      </Box>

      {order.accountOrder && (
        <Alert severity="info" sx={{ mt: 3 }}
          action={user
            ? <Button color="inherit" size="small" component={RouterLink} to={`/orders/${order.orderId}`} sx={{ whiteSpace: 'nowrap' }}>Open</Button>
            : <Button color="inherit" size="small" component={RouterLink} to="/signin" state={{ from: `/orders/${order.orderId}` }}
              sx={{ whiteSpace: 'nowrap' }}>Sign in</Button>}>
          This order was placed with an account. {user ? 'Open it in My orders' : 'Sign in'} to see all of it, cancel it or return items.
        </Alert>
      )}
    </Paper>
  );
}

/** Follow an order without an account: its number and the email it was placed with. */
export default function TrackOrderPage() {
  const [params] = useSearchParams();
  const user = useSelector(selectUser);
  const [track, { data: order, error, isLoading, reset }] = useTrackOrderMutation();
  const [orderNumber, setOrderNumber] = useState(params.get('order')?.replace(/\D/g, '') ?? '');
  const [email, setEmail] = useState(user?.email ?? '');
  const [touched, setTouched] = useState(false);
  const server = fieldErrors(error);
  const problems = {
    orderNumber: /^\d+$/.test(orderNumber.trim().replace(/^#/, '')) ? null : 'Enter your order number',
    email: email.trim() ? null : 'Enter the email you ordered with',
  };

  const submit = async (e) => {
    e.preventDefault();
    setTouched(true);
    if (problems.orderNumber || problems.email) return;
    reset();
    await track({ orderNumber: Number(orderNumber.trim().replace(/^#/, '')), email: email.trim() });
  };

  return (
    <Container maxWidth="sm" sx={{ pt: { xs: 3, md: 5 } }}>
      <Typography variant="h1" sx={{ fontSize: { xs: '2rem', md: '2.5rem' } }}>Track an order</Typography>
      <Typography sx={{ color: 'text.secondary', mt: 1, mb: 3 }}>
        Enter your order number and the email you ordered with; both are in your order confirmation email.
        {user && <> Your own orders are all in <Link component={RouterLink} to="/orders">My orders</Link>.</>}
      </Typography>
      <Box component="form" noValidate onSubmit={submit} sx={{ display: 'grid', gap: 2 }}>
        <TextField label="Order number" value={orderNumber} onChange={(e) => setOrderNumber(e.target.value)}
          slotProps={{ htmlInput: { inputMode: 'numeric', autoComplete: 'off' } }}
          error={Boolean((touched && problems.orderNumber) || server.orderNumber)}
          helperText={(touched && problems.orderNumber) || server.orderNumber} />
        <TextField label="Email" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)}
          error={Boolean((touched && problems.email) || server.email)} helperText={(touched && problems.email) || server.email} />
        {error && !server.orderNumber && !server.email && <Alert severity={error.status === 404 ? 'warning' : 'error'}>{errorMessage(error)}</Alert>}
        <Button type="submit" variant="contained" size="large" disabled={isLoading}>{isLoading ? 'Looking…' : 'Track order'}</Button>
      </Box>
      {order && <TrackedOrder order={order} user={user} />}
    </Container>
  );
}
