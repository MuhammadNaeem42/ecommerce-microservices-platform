import { useMemo, useRef, useState } from 'react';
import { Link as RouterLink, Navigate, useNavigate } from 'react-router';
import { useDispatch, useSelector } from 'react-redux';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { loadStripe } from '@stripe/stripe-js';
import { CardElement, Elements, useElements, useStripe } from '@stripe/react-stripe-js';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import CircularProgress from '@mui/material/CircularProgress';
import Container from '@mui/material/Container';
import FormControlLabel from '@mui/material/FormControlLabel';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Radio from '@mui/material/Radio';
import RadioGroup from '@mui/material/RadioGroup';
import Skeleton from '@mui/material/Skeleton';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import LockOutlined from '@mui/icons-material/LockOutlined';
import {
  useConfirmPaymentMutation, useCreatePaymentIntentMutation, useGetPaymentConfigQuery, usePlaceCashOrderMutation,
} from '../api/paymentApi';
import { errorMessage, fieldErrors } from '../api/api';
import { selectUser } from '../app/authSlice';
import { clearBag, selectBagItems, selectBagSubtotal } from '../app/bagSlice';
import ProductImage from '../components/ProductImage';
import { money, US_STATES } from '../utils/format';
import { palette } from '../theme';

const stripeByKey = new Map();
function stripeFor(key) {
  if (!stripeByKey.has(key)) stripeByKey.set(key, loadStripe(key));
  return stripeByKey.get(key);
}

const ADDRESS_FIELDS = [
  { name: 'firstName', label: 'First name', autoComplete: 'given-name', half: true },
  { name: 'lastName', label: 'Last name', autoComplete: 'family-name', half: true },
  { name: 'email', label: 'Email', autoComplete: 'email', type: 'email', half: true },
  { name: 'phoneNumber', label: 'Phone', autoComplete: 'tel', type: 'tel', half: true },
  { name: 'addressLine1', label: 'Address', autoComplete: 'address-line1' },
  { name: 'addressLine2', label: 'Apartment, suite, etc. (optional)', autoComplete: 'address-line2', optional: true },
  { name: 'city', label: 'City', autoComplete: 'address-level2', half: true },
];

const RULES = {
  email: { pattern: { value: /^[^\s@]+@[^\s@]+\.[^\s@]+$/, message: 'Enter a valid email' } },
  phoneNumber: { pattern: { value: /^\(?\d{3}\)?[-. ]?\d{3}[-. ]?\d{4}$/, message: 'Enter a 10-digit phone number' } },
  zipCode: { pattern: { value: /^\d{5}(-\d{4})?$/, message: 'Enter a valid ZIP code' } },
};

const optionSx = (selected) => ({
  border: 1, borderColor: selected ? palette.ink : 'divider', borderRadius: 1, mx: 0, mb: 1, pr: 2, alignItems: 'flex-start', py: 0.75,
  '& .MuiFormControlLabel-label': { flex: 1, display: 'flex', justifyContent: 'space-between', gap: 2, pt: 1 },
});

function OptionText({ title, detail }) {
  return (
    <span>
      <Box component="span" sx={{ display: 'block', fontWeight: 600 }}>{title}</Box>
      {detail && <Box component="span" sx={{ display: 'block', color: 'text.secondary', fontSize: '0.875rem' }}>{detail}</Box>}
    </span>
  );
}

function CheckoutForm({ config, items, subtotal, onPlaced }) {
  const stripe = useStripe();
  const elements = useElements();
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const user = useSelector(selectUser);
  const [createIntent] = useCreatePaymentIntentMutation();
  const [confirmPayment] = useConfirmPaymentMutation();
  const [placeCashOrder] = usePlaceCashOrderMutation();
  const cardEnabled = config.enabled;
  const cod = config.cashOnDelivery;
  const codEnabled = Boolean(cod?.enabled);
  const pending = useRef(null);
  const [cardComplete, setCardComplete] = useState(false);
  const [cardError, setCardError] = useState(null);
  const [formError, setFormError] = useState(null);
  const [busy, setBusy] = useState(false);

  const { control, handleSubmit, setError, formState: { errors } } = useForm({
    defaultValues: {
      firstName: user?.firstName ?? '', lastName: user?.lastName ?? '', email: user?.email ?? '', phoneNumber: '',
      addressLine1: '', addressLine2: '', city: '', stateCode: '', zipCode: '',
      shippingOption: config.shippingOptions[0]?.id ?? '',
      paymentMethod: cardEnabled ? 'CARD' : 'CASH_ON_DELIVERY',
    },
  });
  const shippingId = useWatch({ control, name: 'shippingOption' });
  const method = useWatch({ control, name: 'paymentMethod' });
  const shipping = config.shippingOptions.find((o) => o.id === shippingId);
  const codFee = Number(cod?.fee ?? 0);
  const cash = method === 'CASH_ON_DELIVERY';
  const total = subtotal + Number(shipping?.price ?? 0) + (cash ? codFee : 0);
  const codTotal = subtotal + Number(shipping?.price ?? 0) + codFee;
  const overCodLimit = cod?.maxOrderTotal != null && codTotal > Number(cod.maxOrderTotal) + 0.001;
  const codBlocked = !user ? 'Sign in to pay with cash on delivery.'
    : overCodLimit ? `Available for orders up to ${money(cod.maxOrderTotal, config.currency)}.` : null;

  /** Puts server field errors on the form; returns true when they explain the failure. */
  const showErrors = (error, address) => {
    let mapped = false;
    Object.entries(fieldErrors(error)).forEach(([field, message]) => {
      const name = field.replace(/^shippingAddress\./, '');
      if (name in address || name === 'shippingOption') {
        setError(name, { message });
        mapped = true;
      }
    });
    if (!mapped || error.status !== 400) setFormError(errorMessage(error));
  };

  const placeCash = async (request, address) => {
    const result = await placeCashOrder({ ...request, expectedTotal: Number(total.toFixed(2)) });
    if (result.error) {
      showErrors(result.error, address);
      return;
    }
    onPlaced();
    await navigate('/order-confirmation', { replace: true, state: { order: result.data, orderId: result.data.orderId } });
    dispatch(clearBag());
  };

  const onSubmit = async ({ shippingOption, paymentMethod, ...address }) => {
    if (paymentMethod === 'CARD' && (!stripe || !elements)) return;
    setFormError(null);
    setBusy(true);
    try {
      const request = {
        items: items.map((i) => ({ productId: i.productId, quantity: i.quantity })),
        shippingOption,
        shippingAddress: { ...address, addressLine2: address.addressLine2 || null },
      };
      if (paymentMethod === 'CASH_ON_DELIVERY') {
        await placeCash(request, address);
        return;
      }
      const key = JSON.stringify(request);
      // Reuse the open PaymentIntent while nothing changed, so a declined card can simply be retried.
      if (pending.current?.key !== key) {
        const result = await createIntent(request);
        if (result.error) {
          showErrors(result.error, address);
          return;
        }
        pending.current = { key, ...result.data };
        if (Math.abs(Number(result.data.total) - total) > 0.001) {
          setFormError(`Prices changed since you added these items. The total is now ${money(result.data.total, result.data.currency)}. Review your bag, then pay again.`);
          return;
        }
      }

      const { orderId, paymentIntentId, clientSecret } = pending.current;
      const { error, paymentIntent } = await stripe.confirmCardPayment(clientSecret, {
        payment_method: {
          card: elements.getElement(CardElement),
          billing_details: {
            name: `${address.firstName} ${address.lastName}`.trim(),
            email: address.email,
            phone: address.phoneNumber,
            address: {
              line1: address.addressLine1, line2: address.addressLine2 || undefined, city: address.city,
              state: address.stateCode, postal_code: address.zipCode, country: 'US',
            },
          },
        },
      });
      const succeeded = paymentIntent?.status === 'succeeded' || error?.payment_intent?.status === 'succeeded';
      if (error && !succeeded) {
        setCardError(error.message ?? 'Your card could not be charged.');
        return;
      }

      const confirmed = await confirmPayment({ orderId, paymentIntentId });
      pending.current = null;
      onPlaced();
      await navigate('/order-confirmation', { replace: true, state: { order: confirmed.data ?? null, orderId } });
      dispatch(clearBag());
    } finally {
      setBusy(false);
    }
  };

  const fieldProps = (field) => ({
    label: field.label,
    fullWidth: true,
    type: field.type ?? 'text',
    autoComplete: field.autoComplete,
    error: Boolean(errors[field.name]),
    helperText: errors[field.name]?.message,
  });

  return (
    <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)}
      sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '1fr 380px' }, gap: { xs: 4, md: 6 }, alignItems: 'start' }}>
      <Box>
        <Typography variant="h3" component="h2" sx={{ mb: 2 }}>Delivery address</Typography>
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
          {ADDRESS_FIELDS.map((f) => (
            <Box key={f.name} sx={{ gridColumn: f.half ? 'auto' : '1 / -1' }}>
              <Controller name={f.name} control={control}
                rules={{ ...(f.optional ? {} : { required: `${f.label} is required` }), ...RULES[f.name] }}
                render={({ field }) => <TextField {...field} {...fieldProps(f)} />} />
            </Box>
          ))}
          <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 2 }}>
            <Controller name="stateCode" control={control} rules={{ required: 'State is required' }}
              render={({ field }) => (
                <TextField {...field} select label="State" error={Boolean(errors.stateCode)} helperText={errors.stateCode?.message}
                  slotProps={{ htmlInput: { autoComplete: 'address-level1' } }}>
                  {US_STATES.map(([code, name]) => <MenuItem key={code} value={code}>{name}</MenuItem>)}
                </TextField>
              )} />
            <Controller name="zipCode" control={control} rules={{ required: 'ZIP code is required', ...RULES.zipCode }}
              render={({ field }) => <TextField {...field} {...fieldProps({ name: 'zipCode', label: 'ZIP code', autoComplete: 'postal-code' })} />} />
          </Box>
        </Box>
        <Typography variant="body2" sx={{ mt: 1.5, color: 'text.secondary' }}>We deliver within the United States.</Typography>

        <Typography variant="h3" component="h2" sx={{ mt: 5, mb: 1.5 }}>Delivery</Typography>
        <Controller name="shippingOption" control={control}
          render={({ field }) => (
            <RadioGroup {...field}>
              {config.shippingOptions.map((o) => (
                <FormControlLabel key={o.id} value={o.id} control={<Radio />}
                  sx={{ border: 1, borderColor: field.value === o.id ? palette.ink : 'divider', borderRadius: 1, mx: 0, mb: 1, pr: 2,
                    '& .MuiFormControlLabel-label': { flex: 1, display: 'flex', justifyContent: 'space-between' } }}
                  label={<><span>{o.label}</span><strong>{Number(o.price) === 0 ? 'Free' : money(o.price, config.currency)}</strong></>} />
              ))}
            </RadioGroup>
          )} />

        <Typography variant="h3" component="h2" sx={{ mt: 5, mb: 1.5 }}>Payment</Typography>
        <Controller name="paymentMethod" control={control}
          render={({ field }) => (
            <RadioGroup {...field} aria-label="Payment method">
              {cardEnabled && (
                <FormControlLabel value="CARD" control={<Radio />} sx={optionSx(field.value === 'CARD')}
                  label={<OptionText title="Card" detail="Pay now with a debit or credit card." />} />
              )}
              {codEnabled && (
                <FormControlLabel value="CASH_ON_DELIVERY" control={<Radio />} disabled={Boolean(codBlocked)}
                  sx={optionSx(field.value === 'CASH_ON_DELIVERY')}
                  label={<>
                    <OptionText title="Cash on delivery" detail={codBlocked ?? 'Pay the courier in cash when your order arrives.'} />
                    <strong>{codFee > 0 ? `+${money(codFee, config.currency)}` : 'No fee'}</strong>
                  </>} />
              )}
            </RadioGroup>
          )} />
        {codEnabled && !user && (
          <Button component={RouterLink} to="/signin" state={{ from: '/checkout' }} variant="outlined" sx={{ mb: 1 }}>
            Sign in to pay on delivery
          </Button>
        )}
        {cardEnabled && (
          <Box sx={{ display: cash ? 'none' : 'block', mt: 1 }}>
            <Box sx={{ border: 1, borderColor: cardError ? 'error.main' : 'divider', borderRadius: 1, p: 1.75, bgcolor: '#FFFFFF' }}>
              <CardElement
                options={{ hidePostalCode: true, style: { base: { fontSize: '16px', color: palette.ink, fontFamily: 'Manrope, system-ui, sans-serif', '::placeholder': { color: palette.muted } } } }}
                onChange={(e) => { setCardComplete(e.complete); setCardError(e.error?.message ?? null); }}
              />
            </Box>
            {cardError && <Typography role="alert" variant="body2" sx={{ color: 'error.main', mt: 1 }}>{cardError}</Typography>}
            <Typography variant="body2" sx={{ mt: 1.5, color: 'text.secondary', display: 'flex', alignItems: 'center', gap: 0.75 }}>
              <LockOutlined sx={{ fontSize: 16 }} /> Card details go straight to Stripe and never touch this store's servers.
            </Typography>
          </Box>
        )}
      </Box>

      <Paper variant="outlined" sx={{ p: 3, position: { md: 'sticky' }, top: { md: 140 } }}>
        <Typography variant="h3" component="h2" sx={{ mb: 2 }}>Your order</Typography>
        <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0, mb: 2 }}>
          {items.map((i) => (
            <Box component="li" key={i.productId} sx={{ display: 'grid', gridTemplateColumns: '48px 1fr auto', gap: 1.5, py: 1, alignItems: 'center' }}>
              <ProductImage src={i.imageUrl} alt="" sx={{ borderRadius: 0.5 }} />
              <Box sx={{ minWidth: 0 }}>
                <Typography variant="body2" sx={{ fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{i.name}</Typography>
                <Typography variant="body2" sx={{ color: 'text.secondary' }}>Qty {i.quantity}</Typography>
              </Box>
              <Typography variant="body2" sx={{ fontWeight: 600 }}>{money(i.price * i.quantity, config.currency)}</Typography>
            </Box>
          ))}
        </Box>
        <Box sx={{ borderTop: 1, borderColor: 'divider', pt: 2 }}>
          <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 0.5 }}><span>Subtotal</span><span>{money(subtotal, config.currency)}</span></Box>
          <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 1 }}>
            <span>Delivery</span><span>{Number(shipping?.price ?? 0) === 0 ? 'Free' : money(shipping.price, config.currency)}</span>
          </Box>
          {cash && codFee > 0 && (
            <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 1 }}><span>Cash on delivery fee</span><span>{money(codFee, config.currency)}</span></Box>
          )}
          <Box sx={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700, fontSize: '1.125rem' }}><span>Total</span><span>{money(total, config.currency)}</span></Box>
        </Box>
        {formError && <Alert severity="error" sx={{ mt: 2 }} action={<Button color="inherit" size="small" component={RouterLink} to="/bag">Bag</Button>}>{formError}</Alert>}
        {cash ? (
          <>
            <Button type="submit" variant="contained" size="large" fullWidth sx={{ mt: 3 }} disabled={busy || Boolean(codBlocked)}
              startIcon={busy ? <CircularProgress size={18} color="inherit" /> : null}>
              {busy ? 'Placing order…' : 'Place order'}
            </Button>
            <Typography variant="body2" sx={{ mt: 1.5, color: 'text.secondary', textAlign: 'center' }}>
              {codBlocked ?? `You pay ${money(total, config.currency)} in cash when it arrives.`}
            </Typography>
          </>
        ) : (
          <Button type="submit" variant="contained" size="large" fullWidth sx={{ mt: 3 }} disabled={!stripe || busy || !cardComplete}
            startIcon={busy ? <CircularProgress size={18} color="inherit" /> : null}>
            {busy ? 'Paying…' : `Pay ${money(total, config.currency)}`}
          </Button>
        )}
      </Paper>
    </Box>
  );
}

export default function CheckoutPage() {
  const items = useSelector(selectBagItems);
  const subtotal = useSelector(selectBagSubtotal);
  const { data: config, isLoading, error } = useGetPaymentConfigQuery();
  const stripePromise = useMemo(() => (config?.enabled ? stripeFor(config.publishableKey) : null), [config]);
  const canPay = config && (config.enabled || config.cashOnDelivery?.enabled);
  // Set once an order is placed: the bag is emptied on the way to the confirmation page, and that must not
  // bounce the shopper to the empty bag instead.
  const [placed, setPlaced] = useState(false);

  if (placed) return null;
  if (items.length === 0 || items.some((i) => !i.available)) return <Navigate to="/bag" replace />;

  return (
    <Container maxWidth="lg" sx={{ pt: { xs: 3, md: 5 } }}>
      <Typography variant="h1" sx={{ mb: 4, fontSize: { xs: '2rem', md: '2.5rem' } }}>Checkout</Typography>
      {isLoading && <Skeleton variant="rectangular" height={420} />}
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {config && !canPay && (
        <Alert severity="info">Payments are not set up on this store yet, so orders cannot be placed. Your bag is saved.</Alert>
      )}
      {canPay && (
        // Elements accepts no Stripe instance, which is the case when only cash on delivery is offered.
        <Elements stripe={stripePromise}>
          <CheckoutForm config={config} items={items} subtotal={subtotal} onPlaced={() => setPlaced(true)} />
        </Elements>
      )}
    </Container>
  );
}
