import { useMemo, useRef, useState } from 'react';
import { Link as RouterLink, Navigate, useNavigate } from 'react-router';
import { useDispatch, useSelector } from 'react-redux';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { loadStripe } from '@stripe/stripe-js';
import { CardElement, Elements, useElements, useStripe } from '@stripe/react-stripe-js';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Checkbox from '@mui/material/Checkbox';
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
import { useCheckDiscountMutation } from '../api/discountsApi';
import { useAddAddressMutation, useGetAddressesQuery } from '../api/authApi';
import { errorMessage, fieldErrors } from '../api/api';
import { selectUser } from '../app/authSlice';
import { clearBag, selectBagItems, selectBagSubtotal, variantLabel } from '../app/bagSlice';
import ProductImage from '../components/ProductImage';
import { money, US_STATES } from '../utils/format';
import { ADDRESS_KEYS, pickAddress, sameAddress, shortAddress } from '../utils/address';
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

/** Code field for the order summary. The server prices the discount; it is checked again when the order is placed. */
function DiscountField({ items, email, applied, onApplied }) {
  const [code, setCode] = useState('');
  const [error, setError] = useState(null);
  const [check, { isLoading }] = useCheckDiscountMutation();

  const apply = async () => {
    const value = code.trim();
    if (!value) {
      setError('Enter a code.');
      return;
    }
    const result = await check({
      code: value,
      items: items.map((i) => ({ productId: i.productId, quantity: i.quantity })),
      email: /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email ?? '') ? email.trim() : null,
    });
    if (result.error) {
      setError(result.error.status === 429 ? 'Too many tries. Wait a minute, then try again.' : errorMessage(result.error));
      return;
    }
    setError(null);
    setCode('');
    onApplied(result.data);
  };

  if (applied) {
    return (
      <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1, mb: 1.5,
        border: 1, borderColor: 'divider', borderRadius: 1, px: 1.5, py: 1 }}>
        <Box sx={{ minWidth: 0 }}>
          <Typography variant="body2" sx={{ fontWeight: 700 }}>{applied.code}</Typography>
          <Typography variant="body2" sx={{ color: 'text.secondary' }}>{applied.label}</Typography>
        </Box>
        <Button size="small" onClick={() => onApplied(null)} aria-label={`Remove code ${applied.code}`}>Remove</Button>
      </Box>
    );
  }
  return (
    <Box sx={{ display: 'flex', gap: 1, alignItems: 'flex-start', mb: 1.5 }}>
      <TextField size="small" label="Discount code" value={code} fullWidth
        onChange={(e) => { setCode(e.target.value.toUpperCase()); setError(null); }}
        onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); apply(); } }}
        error={Boolean(error)} helperText={error}
        slotProps={{ htmlInput: { maxLength: 32, autoCapitalize: 'characters', spellCheck: false } }} />
      <Button variant="outlined" onClick={apply} disabled={isLoading} sx={{ flexShrink: 0, height: 40 }}>Apply</Button>
    </Box>
  );
}

const MAX_SAVED_ADDRESSES = 10;

/** Saved addresses to start from; choosing one fills in the form, which stays editable. */
function SavedAddressChooser({ addresses, chosen, onChoose }) {
  return (
    <RadioGroup value={String(chosen)} onChange={(e) => onChoose(e.target.value)} aria-label="Saved addresses" sx={{ mb: 2.5 }}>
      {addresses.map((a) => (
        <FormControlLabel key={a.id} value={String(a.id)} control={<Radio />} sx={optionSx(String(chosen) === String(a.id))}
          label={<OptionText title={a.label || `${a.firstName} ${a.lastName}`} detail={shortAddress(a)} />} />
      ))}
      <FormControlLabel value="new" control={<Radio />} sx={optionSx(chosen === 'new')}
        label={<OptionText title="A different address" detail="Fill in the form below." />} />
    </RadioGroup>
  );
}

function CheckoutForm({ config, items, subtotal, onPlaced, savedAddresses }) {
  const stripe = useStripe();
  const elements = useElements();
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const user = useSelector(selectUser);
  const [createIntent] = useCreatePaymentIntentMutation();
  const [confirmPayment] = useConfirmPaymentMutation();
  const [placeCashOrder] = usePlaceCashOrderMutation();
  const [addAddress] = useAddAddressMutation();
  const startAddress = savedAddresses.find((a) => a.isDefault) ?? savedAddresses[0] ?? null;
  const [chosenAddress, setChosenAddress] = useState(startAddress ? startAddress.id : 'new');
  const [saveAddress, setSaveAddress] = useState(savedAddresses.length === 0);
  const cardEnabled = config.enabled;
  const cod = config.cashOnDelivery;
  const codEnabled = Boolean(cod?.enabled);
  const pending = useRef(null);
  const [cardComplete, setCardComplete] = useState(false);
  const [cardError, setCardError] = useState(null);
  const [formError, setFormError] = useState(null);
  const [busy, setBusy] = useState(false);

  // A code is priced for the items it was applied to; if the bag changes (another tab), it has to be applied again.
  const itemsKey = items.map((i) => `${i.key}x${i.quantity}`).join(',');
  const [appliedCode, setAppliedCode] = useState(null);
  const discount = appliedCode?.itemsKey === itemsKey ? appliedCode : null;
  const setDiscount = (data) => setAppliedCode(data ? { ...data, itemsKey } : null);

  const { control, handleSubmit, setError, setValue, clearErrors, formState: { errors } } = useForm({
    defaultValues: {
      firstName: user?.firstName ?? '', lastName: user?.lastName ?? '', email: user?.email ?? '', phoneNumber: '',
      addressLine1: '', addressLine2: '', city: '', stateCode: '', zipCode: '',
      ...(startAddress ? Object.fromEntries(ADDRESS_KEYS.map((k) => [k, startAddress[k] ?? ''])) : {}),
      shippingOption: config.shippingOptions[0]?.id ?? '',
      paymentMethod: cardEnabled ? 'CARD' : 'CASH_ON_DELIVERY',
    },
  });
  const shippingId = useWatch({ control, name: 'shippingOption' });
  const email = useWatch({ control, name: 'email' });
  const method = useWatch({ control, name: 'paymentMethod' });
  const addressValues = useWatch({ control, name: ADDRESS_KEYS });
  const typedAddress = Object.fromEntries(ADDRESS_KEYS.map((k, i) => [k, addressValues[i]]));
  const offerToSave = Boolean(user) && savedAddresses.length < MAX_SAVED_ADDRESSES
    && !savedAddresses.some((a) => sameAddress(a, typedAddress));

  const chooseAddress = (value) => {
    const saved = savedAddresses.find((a) => String(a.id) === value);
    setChosenAddress(saved ? saved.id : 'new');
    ADDRESS_KEYS.forEach((k) => {
      const fresh = k === 'firstName' ? user?.firstName : k === 'lastName' ? user?.lastName : '';
      setValue(k, (saved ? saved[k] : fresh) ?? '');
    });
    clearErrors(ADDRESS_KEYS);
  };

  /** Keeps a new address in the address book once the order is placed (never holds up the order). */
  const rememberAddress = async (address) => {
    if (!offerToSave || !saveAddress) return;
    await addAddress({ ...pickAddress(address), label: null, isDefault: savedAddresses.length === 0 });
  };
  const shipping = config.shippingOptions.find((o) => o.id === shippingId);
  const codFee = Number(cod?.fee ?? 0);
  const cash = method === 'CASH_ON_DELIVERY';
  const off = Number(discount?.discount ?? 0);
  const total = subtotal - off + Number(shipping?.price ?? 0) + (cash ? codFee : 0);
  const codTotal = subtotal - off + Number(shipping?.price ?? 0) + codFee;
  const overCodLimit = cod?.maxOrderTotal != null && codTotal > Number(cod.maxOrderTotal) + 0.001;
  const codBlocked = !user ? 'Sign in to pay with cash on delivery.'
    : overCodLimit ? `Available for orders up to ${money(cod.maxOrderTotal, config.currency)}.` : null;

  /** Puts server field errors on the form; returns true when they explain the failure. */
  const showErrors = (error, address) => {
    let mapped = false;
    const codeProblem = fieldErrors(error).discountCode;
    if (codeProblem) {
      // the code expired or ran out after it was applied: the customer has to see the new total first
      setDiscount(null);
      setFormError(`${codeProblem} It has been removed from your order; check the new total, then try again.`);
      return;
    }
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
    await rememberAddress(address);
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
        items: items.map((i) => ({ productId: i.productId, quantity: i.quantity, ...(i.variantId ? { variantId: i.variantId } : {}) })),
        shippingOption,
        shippingAddress: { ...address, addressLine2: address.addressLine2 || null },
        discountCode: discount?.code ?? null,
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
      await rememberAddress(address);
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
        {savedAddresses.length > 0 && (
          <SavedAddressChooser addresses={savedAddresses} chosen={chosenAddress} onChoose={chooseAddress} />
        )}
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
        {offerToSave && (
          <FormControlLabel sx={{ mt: 1 }} label="Save this address to my account for next time"
            control={<Checkbox checked={saveAddress} onChange={(e) => setSaveAddress(e.target.checked)} />} />
        )}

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
            <Box component="li" key={i.key} sx={{ display: 'grid', gridTemplateColumns: '48px 1fr auto', gap: 1.5, py: 1, alignItems: 'center' }}>
              <ProductImage src={i.imageUrl} alt="" sx={{ borderRadius: 0.5 }} />
              <Box sx={{ minWidth: 0 }}>
                <Typography variant="body2" sx={{ fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{i.name}</Typography>
                <Typography variant="body2" sx={{ color: 'text.secondary' }}>{[variantLabel(i), `Qty ${i.quantity}`].filter(Boolean).join(' · ')}</Typography>
              </Box>
              <Typography variant="body2" sx={{ fontWeight: 600 }}>{money(i.price * i.quantity, config.currency)}</Typography>
            </Box>
          ))}
        </Box>
        <Box sx={{ borderTop: 1, borderColor: 'divider', pt: 2 }}>
          <DiscountField items={items} email={email} applied={discount} onApplied={setDiscount} />
          <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 0.5 }}><span>Subtotal</span><span>{money(subtotal, config.currency)}</span></Box>
          {off > 0 && (
            <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 0.5 }}>
              <span>Discount ({discount.code})</span><span>−{money(off, config.currency)}</span>
            </Box>
          )}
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
  const user = useSelector(selectUser);
  // signed-in customers start from their saved addresses (if that fails, they simply type one)
  const { data: savedAddresses, isLoading: addressesLoading } = useGetAddressesQuery(undefined, { skip: !user });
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
      {(isLoading || (user && addressesLoading)) && <Skeleton variant="rectangular" height={420} />}
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {config && !canPay && (
        <Alert severity="info">Payments are not set up on this store yet, so orders cannot be placed. Your bag is saved.</Alert>
      )}
      {canPay && !(user && addressesLoading) && (
        // Elements accepts no Stripe instance, which is the case when only cash on delivery is offered.
        <Elements stripe={stripePromise}>
          <CheckoutForm config={config} items={items} subtotal={subtotal} onPlaced={() => setPlaced(true)}
            savedAddresses={savedAddresses ?? []} />
        </Elements>
      )}
    </Container>
  );
}
