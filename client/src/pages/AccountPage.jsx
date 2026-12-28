import { useState } from 'react';
import { Link as RouterLink } from 'react-router';
import { useSelector } from 'react-redux';
import { Controller, useForm } from 'react-hook-form';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Checkbox from '@mui/material/Checkbox';
import Chip from '@mui/material/Chip';
import Container from '@mui/material/Container';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import FormControlLabel from '@mui/material/FormControlLabel';
import Link from '@mui/material/Link';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import {
  useAddAddressMutation, useChangePasswordMutation, useDeleteAddressMutation, useForgotPasswordMutation,
  useGetAddressesQuery, useUpdateAddressMutation, useUpdateProfileMutation,
} from '../api/authApi';
import { errorMessage, fieldErrors } from '../api/api';
import { selectUser } from '../app/authSlice';
import { addressLines, PHONE_RULE, pickAddress, ZIP_RULE } from '../utils/address';
import { dateTime, US_STATES } from '../utils/format';
import { ConfirmDialog } from './admin/common';
import { useToast } from './admin/helpers';

function Section({ title, description, action, children }) {
  return (
    <Paper variant="outlined" component="section" sx={{ p: { xs: 2.5, md: 3 }, mb: 3 }}>
      <Box sx={{ display: 'flex', alignItems: 'baseline', justifyContent: 'space-between', gap: 2, mb: description ? 0.5 : 2 }}>
        <Typography variant="h3" component="h2">{title}</Typography>
        {action}
      </Box>
      {description && <Typography sx={{ color: 'text.secondary', mb: 2.5 }}>{description}</Typography>}
      {children}
    </Paper>
  );
}

/** A text field wired to react-hook-form, showing client and server errors. */
function Field({ control, name, rules, server = {}, ...props }) {
  return (
    <Controller name={name} control={control} rules={rules}
      render={({ field, fieldState }) => (
        <TextField {...field} {...props} fullWidth error={Boolean(fieldState.error || server[name])}
          helperText={fieldState.error?.message ?? server[name]} />
      )} />
  );
}

function ProfileSection({ user, showToast }) {
  const [update, { error, isLoading }] = useUpdateProfileMutation();
  const { control, handleSubmit, formState: { isDirty }, reset } = useForm({
    defaultValues: { firstName: user.firstName ?? '', lastName: user.lastName ?? '' },
  });
  const onSubmit = async (values) => {
    const result = await update({ firstName: values.firstName.trim(), lastName: values.lastName.trim() });
    if (!result.error) {
      reset({ firstName: result.data.user.firstName, lastName: result.data.user.lastName });
      showToast('Name saved');
    }
  };
  const server = fieldErrors(error);
  return (
    <Section title="Profile">
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)} sx={{ display: 'grid', gap: 2 }}>
        {error && error.status !== 400 && <Alert severity="error">{errorMessage(error)}</Alert>}
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
          <Field control={control} name="firstName" label="First name" autoComplete="given-name" server={server}
            rules={{ required: 'First name is required', maxLength: { value: 60, message: 'At most 60 characters' } }} />
          <Field control={control} name="lastName" label="Last name" autoComplete="family-name" server={server}
            rules={{ required: 'Last name is required', maxLength: { value: 60, message: 'At most 60 characters' } }} />
        </Box>
        <Box component="dl" sx={{ display: 'grid', gridTemplateColumns: 'max-content 1fr', columnGap: 3, rowGap: 0.75, m: 0,
          '& dt': { color: 'text.secondary' }, '& dd': { m: 0, wordBreak: 'break-word' } }}>
          <dt>Email</dt><dd>{user.email}</dd>
          <dt>Username</dt><dd>{user.username}</dd>
          <dt>Sign-in</dt><dd>{user.googleAccount ? 'Google' : 'Password'}{user.googleAccount && user.hasPassword ? ' or password' : ''}</dd>
        </Box>
        <Typography variant="body2" sx={{ color: 'text.secondary' }}>
          Your email and username can't be changed here. Reviews show your first name and last initial.
        </Typography>
        <Box><Button type="submit" variant="contained" disabled={!isDirty || isLoading}>{isLoading ? 'Saving…' : 'Save name'}</Button></Box>
      </Box>
    </Section>
  );
}

function PasswordSection({ user, showToast }) {
  const [change, { error, isLoading }] = useChangePasswordMutation();
  const [sendLink, { data: linkSent, error: linkError, isLoading: sending }] = useForgotPasswordMutation();
  const { control, handleSubmit, getValues, reset } = useForm({ defaultValues: { currentPassword: '', newPassword: '', confirm: '' } });

  if (!user.hasPassword) {
    return (
      <Section title="Password" description="You sign in with Google, so your account has no password. To add one, we'll email you a link to choose it.">
        {linkSent ? (
          <Alert severity="success">We sent a link to {user.email}. It works for 30 minutes.</Alert>
        ) : (
          <>
            {linkError && <Alert severity="error" sx={{ mb: 2 }}>{linkError.status === 429 ? 'Too many tries. Wait a minute, then try again.' : errorMessage(linkError)}</Alert>}
            <Button variant="contained" onClick={() => sendLink(user.email)} disabled={sending}>{sending ? 'Sending…' : 'Email me a link'}</Button>
          </>
        )}
      </Section>
    );
  }

  const onSubmit = async ({ currentPassword, newPassword }) => {
    const result = await change({ currentPassword, newPassword });
    if (!result.error) {
      reset();
      showToast('Password changed');
    }
  };
  const server = fieldErrors(error);
  const changed = user.passwordChangedAt ? `Last changed ${dateTime(user.passwordChangedAt)}.` : null;
  return (
    <Section title="Password"
      description={<>{changed} Forgot it? <Link component={RouterLink} to="/forgot-password">Get a reset link</Link>.</>}>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)} sx={{ display: 'grid', gap: 2, maxWidth: 420 }}>
        {error && !Object.keys(server).length && (
          <Alert severity="error">{error.status === 429 ? 'Too many tries. Wait a minute, then try again.' : errorMessage(error)}</Alert>
        )}
        <Field control={control} name="currentPassword" label="Current password" type="password" autoComplete="current-password"
          rules={{ required: 'Enter your current password' }} server={server} />
        <Field control={control} name="newPassword" label="New password" type="password" autoComplete="new-password"
          rules={{ required: 'Enter a new password', minLength: { value: 8, message: 'At least 8 characters' } }} server={server} />
        <Field control={control} name="confirm" label="New password again" type="password" autoComplete="new-password"
          rules={{ required: 'Enter it again', validate: (v) => v === getValues('newPassword') || "The passwords don't match" }} />
        <Typography variant="body2" sx={{ color: 'text.secondary' }}>
          Devices that are already signed in stay signed in until their sign-in expires.
        </Typography>
        <Box><Button type="submit" variant="contained" disabled={isLoading}>{isLoading ? 'Saving…' : 'Change password'}</Button></Box>
      </Box>
    </Section>
  );
}

const EMPTY = { label: '', firstName: '', lastName: '', phoneNumber: '', addressLine1: '', addressLine2: '', city: '', stateCode: '', zipCode: '', isDefault: false };

function AddressDialog({ open, address, user, onClose, onSaved }) {
  const [add, addState] = useAddAddressMutation();
  const [update, updateState] = useUpdateAddressMutation();
  const { error, isLoading } = address ? updateState : addState;
  const { control, handleSubmit } = useForm({
    defaultValues: address
      ? { ...EMPTY, ...address, label: address.label ?? '', addressLine2: address.addressLine2 ?? '' }
      : { ...EMPTY, firstName: user.firstName ?? '', lastName: user.lastName ?? '' },
  });
  const onSubmit = async (values) => {
    const body = { ...pickAddress(values), label: values.label.trim() || null, isDefault: values.isDefault };
    const result = address ? await update({ id: address.id, body }) : await add(body);
    if (!result.error) onSaved(address ? 'Address saved' : 'Address added');
  };
  const server = fieldErrors(error);
  return (
    <Dialog open={open} onClose={isLoading ? undefined : onClose} maxWidth="sm" fullWidth>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)}>
        <DialogTitle>{address ? 'Edit address' : 'Add an address'}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2, pt: '8px !important' }}>
          {error && error.status !== 400 && <Alert severity="error" sx={{ gridColumn: '1 / -1' }}>{errorMessage(error)}</Alert>}
          <Box sx={{ gridColumn: '1 / -1' }}>
            <Field control={control} name="label" label="Name for this address (optional)" placeholder="Home, Work…" server={server}
              rules={{ maxLength: { value: 40, message: 'At most 40 characters' } }} />
          </Box>
          <Field control={control} name="firstName" label="First name" autoComplete="given-name" server={server} rules={{ required: 'First name is required' }} />
          <Field control={control} name="lastName" label="Last name" autoComplete="family-name" server={server} rules={{ required: 'Last name is required' }} />
          <Box sx={{ gridColumn: '1 / -1' }}>
            <Field control={control} name="addressLine1" label="Address" autoComplete="address-line1" server={server} rules={{ required: 'Address is required' }} />
          </Box>
          <Box sx={{ gridColumn: '1 / -1' }}>
            <Field control={control} name="addressLine2" label="Apartment, suite, etc. (optional)" autoComplete="address-line2" server={server} />
          </Box>
          <Field control={control} name="city" label="City" autoComplete="address-level2" server={server} rules={{ required: 'City is required' }} />
          <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 2 }}>
            <Field control={control} name="stateCode" label="State" select server={server} rules={{ required: 'State is required' }}
              slotProps={{ htmlInput: { autoComplete: 'address-level1' } }}>
              {US_STATES.map(([code, name]) => <MenuItem key={code} value={code}>{name}</MenuItem>)}
            </Field>
            <Field control={control} name="zipCode" label="ZIP code" autoComplete="postal-code" server={server} rules={{ required: 'ZIP code is required', ...ZIP_RULE }} />
          </Box>
          <Field control={control} name="phoneNumber" label="Phone" type="tel" autoComplete="tel" server={server} rules={{ required: 'Phone is required', ...PHONE_RULE }} />
          {!address?.isDefault && (
            <Controller name="isDefault" control={control}
              render={({ field }) => (
                <FormControlLabel sx={{ gridColumn: '1 / -1' }} label="Start checkout with this address"
                  control={<Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)} />} />
              )} />
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={isLoading}>{isLoading ? 'Saving…' : address ? 'Save address' : 'Add address'}</Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

function AddressesSection({ user, showToast }) {
  const { data: addresses, isLoading, error } = useGetAddressesQuery();
  const [update] = useUpdateAddressMutation();
  const [remove, { isLoading: deleting, error: deleteError, reset: resetDelete }] = useDeleteAddressMutation();
  const [editing, setEditing] = useState(null); // null: closed, 'new', or an address
  const [toDelete, setToDelete] = useState(null);
  const full = (addresses?.length ?? 0) >= 10;

  const makeDefault = async (a) => {
    const result = await update({ id: a.id, body: { ...pickAddress(a), label: a.label, isDefault: true } });
    showToast(result.error ? errorMessage(result.error) : 'Checkout now starts with this address', result.error ? 'error' : undefined);
  };
  const confirmDelete = async () => {
    const result = await remove(toDelete.id);
    if (!result.error) {
      setToDelete(null);
      showToast('Address deleted');
    }
  };

  return (
    <Section title="Addresses" description="Saved addresses fill in the delivery form at checkout. You can keep up to 10."
      action={<Button onClick={() => setEditing('new')} disabled={full || isLoading}>Add address</Button>}>
      {isLoading && <Skeleton variant="rectangular" height={96} />}
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {addresses?.length === 0 && (
        <Typography sx={{ color: 'text.secondary' }}>
          No saved addresses yet. Add one here, or tick "Save this address" when you check out.
        </Typography>
      )}
      <Box component="ul" sx={{ listStyle: 'none', p: 0, m: 0, display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
        {addresses?.map((a) => (
          <Box component="li" key={a.id}
            sx={{ border: 1, borderColor: a.isDefault ? 'text.primary' : 'divider', borderRadius: 1, p: 2, display: 'flex', flexDirection: 'column' }}>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 0.75, minHeight: 24 }}>
              {a.label && <Typography sx={{ fontWeight: 700 }}>{a.label}</Typography>}
              {a.isDefault && <Chip size="small" label="Default" />}
            </Box>
            {addressLines(a).map((line, i) => (
              <Typography key={i} variant="body2" sx={{ color: i === 0 ? 'text.primary' : 'text.secondary' }}>{line}</Typography>
            ))}
            <Box sx={{ display: 'flex', gap: 0.5, mt: 'auto', pt: 1.5, ml: -1 }}>
              <Button size="small" onClick={() => setEditing(a)}>Edit</Button>
              {!a.isDefault && <Button size="small" onClick={() => makeDefault(a)}>Make default</Button>}
              <Button size="small" color="error" onClick={() => { resetDelete(); setToDelete(a); }}>Delete</Button>
            </Box>
          </Box>
        ))}
      </Box>
      {editing && (
        <AddressDialog open address={editing === 'new' ? null : editing} user={user} onClose={() => setEditing(null)}
          onSaved={(message) => { setEditing(null); showToast(message); }} />
      )}
      <ConfirmDialog open={Boolean(toDelete)} title="Delete this address?" confirmLabel="Delete address" busy={deleting}
        onConfirm={confirmDelete} onClose={() => setToDelete(null)}>
        {toDelete && addressLines(toDelete).slice(0, 3).join(', ')}. Orders already sent there keep their address.
        {deleteError && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(deleteError)}</Alert>}
      </ConfirmDialog>
    </Section>
  );
}

export default function AccountPage() {
  const user = useSelector(selectUser);
  const [toast, showToast] = useToast();
  return (
    <Container maxWidth="md" sx={{ pt: { xs: 3, md: 5 } }}>
      <Typography variant="h1" sx={{ fontSize: { xs: '2rem', md: '2.5rem' }, mb: 1 }}>Your account</Typography>
      <Typography sx={{ color: 'text.secondary', mb: 4 }}>
        Also see <Link component={RouterLink} to="/orders">your orders</Link> and <Link component={RouterLink} to="/saved">saved items</Link>.
      </Typography>
      <ProfileSection key={`${user.firstName}|${user.lastName}`} user={user} showToast={showToast} />
      <PasswordSection user={user} showToast={showToast} />
      <AddressesSection user={user} showToast={showToast} />
      {toast}
    </Container>
  );
}
