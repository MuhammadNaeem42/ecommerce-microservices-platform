import { Controller, useForm } from 'react-hook-form';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import TextField from '@mui/material/TextField';
import { errorMessage, fieldErrors } from '../../api/api';

/** The same rule as seller-account-service: a letter or digit first, then letters, digits, spaces and & ' . , - */
const NAME = /^[\p{L}\p{N}][\p{L}\p{N} &'.,-]*$/u;
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;

/** A shop's name, description and contact email: applying, applying again, or editing. */
export default function ShopForm({ initial, submitLabel, busyLabel = 'Sending…', onSubmit, busy, error, onCancel }) {
  const { control, handleSubmit } = useForm({
    defaultValues: { name: initial?.name ?? '', description: initial?.description ?? '', contactEmail: initial?.contactEmail ?? '' },
  });
  const server = fieldErrors(error);
  const submit = (values) => onSubmit({
    name: values.name.trim().replace(/\s+/g, ' '),
    description: values.description.trim() || null,
    contactEmail: values.contactEmail.trim(),
  });

  return (
    <Box component="form" noValidate onSubmit={handleSubmit(submit)} sx={{ display: 'grid', gap: 2.5 }}>
      <Controller name="name" control={control}
        rules={{
          validate: (v) => {
            const name = v.trim().replace(/\s+/g, ' ');
            if (!name) return 'Give your shop a name';
            if (name.length < 2 || name.length > 60) return 'Use 2 to 60 characters';
            return NAME.test(name) || "Use letters, numbers, spaces and & ' . , - only";
          },
        }}
        render={({ field, fieldState }) => (
          <TextField {...field} label="Shop name" fullWidth autoComplete="organization"
            error={Boolean(fieldState.error || server.name)}
            helperText={fieldState.error?.message ?? server.name ?? 'Shoppers see it on your products and on your shop page.'} />
        )} />
      <Controller name="description" control={control}
        rules={{ maxLength: { value: 1000, message: 'Keep it under 1000 characters' } }}
        render={({ field, fieldState }) => (
          <TextField {...field} label="About your shop (optional)" fullWidth multiline minRows={4}
            error={Boolean(fieldState.error || server.description)}
            helperText={fieldState.error?.message ?? server.description ?? 'What you sell and what makes it yours. Shown on your shop page.'} />
        )} />
      <Controller name="contactEmail" control={control}
        rules={{ validate: (v) => (!v.trim() ? 'Enter an email for the store to reach you' : EMAIL.test(v.trim()) || 'Enter a valid email') }}
        render={({ field, fieldState }) => (
          <TextField {...field} label="Email for the store" type="email" fullWidth autoComplete="email"
            error={Boolean(fieldState.error || server.contactEmail)}
            helperText={fieldState.error?.message ?? server.contactEmail ?? "The store emails you here about your shop. Shoppers don't see it."} />
        )} />
      {error && error.status !== 400 && <Alert severity="error">{errorMessage(error)}</Alert>}
      <Box sx={{ display: 'flex', gap: 1, justifyContent: 'flex-end' }}>
        {onCancel && <Button onClick={onCancel} disabled={busy}>Cancel</Button>}
        <Button type="submit" variant="contained" disabled={busy}>{busy ? busyLabel : submitLabel}</Button>
      </Box>
    </Box>
  );
}
