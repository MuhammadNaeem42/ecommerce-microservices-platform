import { useState } from 'react';
import { useSelector } from 'react-redux';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import MenuItem from '@mui/material/MenuItem';
import TextField from '@mui/material/TextField';
import { useCreateStockAlertMutation } from '../api/catalogApi';
import { errorMessage, fieldErrors } from '../api/api';
import { selectUser } from '../app/authSlice';

const label = (v) => [v.color, v.size].filter(Boolean).join(', ');

/**
 * "Email me when it's back" for a sold-out product, or for one of its sold-out colours/sizes. With the whole
 * product sold out, "Any" is offered too. One email is sent, whatever brings it back.
 */
export default function BackInStockForm({ product, variants }) {
  const user = useSelector(selectUser);
  const [create, { error, isLoading }] = useCreateStockAlertMutation();
  const soldOut = variants.filter((v) => v.stock === 0);
  const anyAllowed = !product.inStock;
  const [variantId, setVariantId] = useState(() => (soldOut.length === 1 && !anyAllowed ? soldOut[0].id : anyAllowed ? 'any' : ''));
  const [email, setEmail] = useState(user?.email ?? '');
  const [touched, setTouched] = useState(false);
  const [done, setDone] = useState(null);
  const server = fieldErrors(error);
  const needsChoice = soldOut.length > 0 && variantId === '';

  if (done) {
    return (
      <Alert severity="success" sx={{ mb: 2 }} onClose={() => setDone(null)}>
        {done.already && "You're already on the list. "}We'll email {done.email} when {done.what} is back. Just once.
      </Alert>
    );
  }

  const submit = async (e) => {
    e.preventDefault();
    setTouched(true);
    if (needsChoice || !email.trim()) return;
    const chosen = soldOut.find((v) => v.id === variantId);
    const result = await create({ productId: product.id, variantId: chosen?.id ?? null, email: email.trim() });
    if (!result.error) setDone({ email: email.trim(), what: chosen ? label(chosen) : 'it', already: result.data.alreadyWaiting });
  };

  return (
    <Box component="form" noValidate onSubmit={submit} aria-label="Email me when it's back"
      sx={{ display: 'flex', flexWrap: 'wrap', gap: 1.5, alignItems: 'flex-start', mb: 2 }}>
      {soldOut.length > 0 && (
        <TextField select label={variants.some((v) => v.size) ? 'Size' : 'Colour'} value={variantId}
          onChange={(e) => setVariantId(e.target.value)} sx={{ width: 170 }}
          error={touched && needsChoice} helperText={touched && needsChoice ? 'Choose one' : ' '}>
          {anyAllowed && <MenuItem value="any">Any</MenuItem>}
          {soldOut.map((v) => <MenuItem key={v.id} value={v.id}>{label(v)}</MenuItem>)}
        </TextField>
      )}
      <TextField label="Email" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)}
        sx={{ flex: 1, minWidth: 220 }} error={Boolean((touched && !email.trim()) || server.email)}
        helperText={(touched && !email.trim() ? 'Enter your email' : server.email) ?? ' '} />
      <Button type="submit" variant="contained" size="large" disabled={isLoading} sx={{ height: 56 }}>
        {isLoading ? 'Saving…' : "Email me when it's back"}
      </Button>
      {error && !server.email && <Alert severity="error" sx={{ flexBasis: '100%' }}>{errorMessage(error)}</Alert>}
    </Box>
  );
}
