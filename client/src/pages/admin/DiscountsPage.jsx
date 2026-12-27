import { useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import FormControlLabel from '@mui/material/FormControlLabel';
import InputAdornment from '@mui/material/InputAdornment';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Switch from '@mui/material/Switch';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableContainer from '@mui/material/TableContainer';
import TableHead from '@mui/material/TableHead';
import TableRow from '@mui/material/TableRow';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import AddIcon from '@mui/icons-material/Add';
import { useDeleteDiscountMutation, useGetDiscountsQuery, useSaveDiscountMutation } from '../../api/discountsApi';
import { useGetPaymentConfigQuery } from '../../api/paymentApi';
import { errorMessage, fieldErrors } from '../../api/api';
import { shortDate } from '../../utils/format';
import { ConfirmDialog, PageHeader } from './common';
import { useToast } from './helpers';

const EMPTY = { code: '', description: '', type: 'PERCENT', amount: '', minSubtotal: '', endsOn: '', usageLimit: '', oncePerCustomer: false, active: true };

/** "2027-01-31" -> the end of that day in the admin's time zone, as an ISO instant. */
const endOfDay = (date) => (date ? new Date(`${date}T23:59:59.999`).toISOString() : null);
const localDate = (iso) => {
  if (!iso) return '';
  const d = new Date(iso);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};

function status(d) {
  if (!d.active) return { label: 'Paused', color: 'text.secondary' };
  if (d.expired) return { label: 'Ended', color: 'text.secondary' };
  if (d.usageLimit != null && d.uses >= d.usageLimit) return { label: 'Used up', color: 'warning.main' };
  return { label: 'Active', color: 'success.main' };
}

function DiscountForm({ discount, currency, onClose, onSaved }) {
  const [form, setForm] = useState(() => (discount ? {
    code: discount.code, description: discount.description ?? '', type: discount.type, amount: String(discount.amount),
    minSubtotal: discount.minSubtotal != null ? String(discount.minSubtotal) : '', endsOn: localDate(discount.expiresAt),
    usageLimit: discount.usageLimit != null ? String(discount.usageLimit) : '', oncePerCustomer: discount.oncePerCustomer,
    active: discount.active,
  } : EMPTY));
  const [save, { isLoading, error }] = useSaveDiscountMutation();
  const errors = fieldErrors(error);
  const set = (name) => (e) => setForm((f) => ({ ...f, [name]: e.target.type === 'checkbox' ? e.target.checked : e.target.value }));
  const unit = currency?.toUpperCase();

  const submit = async (event) => {
    event.preventDefault();
    const body = {
      code: form.code.trim(), description: form.description.trim() || null, type: form.type,
      amount: form.amount === '' ? null : Number(form.amount),
      minSubtotal: form.minSubtotal === '' ? null : Number(form.minSubtotal),
      expiresAt: endOfDay(form.endsOn), usageLimit: form.usageLimit === '' ? null : Number(form.usageLimit),
      oncePerCustomer: form.oncePerCustomer, active: form.active,
    };
    const result = await save({ id: discount?.id, body });
    if (!result.error) onSaved(result.data);
  };

  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="sm" fullWidth>
      <Box component="form" noValidate onSubmit={submit}>
        <DialogTitle>{discount ? `Edit ${discount.code}` : 'New discount code'}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2, pt: '8px !important' }}>
          <TextField label="Code" value={form.code} onChange={(e) => setForm((f) => ({ ...f, code: e.target.value.toUpperCase() }))}
            required autoFocus error={Boolean(errors.code)}
            helperText={errors.code ?? (discount?.uses ? 'Used by orders, so it cannot be renamed' : 'What customers type, e.g. SPRING15')}
            disabled={Boolean(discount?.uses)} slotProps={{ htmlInput: { maxLength: 32, spellCheck: false } }} />
          <TextField select label="Type" value={form.type} onChange={set('type')}>
            <MenuItem value="PERCENT">Percentage off</MenuItem>
            <MenuItem value="FIXED">Amount off</MenuItem>
          </TextField>
          <TextField label={form.type === 'PERCENT' ? 'Percentage' : 'Amount'} value={form.amount} onChange={set('amount')} required
            type="number" error={Boolean(errors.amount)} helperText={errors.amount ?? 'Taken off the items, not delivery'}
            slotProps={{ htmlInput: { min: 0.01, step: 0.01, max: form.type === 'PERCENT' ? 100 : undefined },
              input: { endAdornment: <InputAdornment position="end">{form.type === 'PERCENT' ? '%' : unit}</InputAdornment> } }} />
          <TextField label="Minimum spend" value={form.minSubtotal} onChange={set('minSubtotal')} type="number"
            error={Boolean(errors.minSubtotal)} helperText={errors.minSubtotal ?? 'Optional: items subtotal to qualify'}
            slotProps={{ htmlInput: { min: 0, step: 0.01 }, input: { endAdornment: <InputAdornment position="end">{unit}</InputAdornment> } }} />
          <TextField label="Last day" value={form.endsOn} onChange={set('endsOn')} type="date"
            helperText="Optional: works until the end of this day" slotProps={{ inputLabel: { shrink: true } }} />
          <TextField label="Total uses" value={form.usageLimit} onChange={set('usageLimit')} type="number"
            error={Boolean(errors.usageLimit)} helperText={errors.usageLimit ?? 'Optional: across all customers'}
            slotProps={{ htmlInput: { min: 1, step: 1 } }} />
          <TextField label="Note for admins" value={form.description} onChange={set('description')}
            helperText="Optional, never shown to customers" sx={{ gridColumn: '1 / -1' }} slotProps={{ htmlInput: { maxLength: 200 } }} />
          <FormControlLabel sx={{ gridColumn: '1 / -1' }}
            control={<Switch checked={form.oncePerCustomer} onChange={set('oncePerCustomer')} />}
            label="Once per customer (by email address and account)" />
          <FormControlLabel sx={{ gridColumn: '1 / -1', mt: -1 }}
            control={<Switch checked={form.active} onChange={set('active')} />}
            label="Customers can use it now" />
          {error && !Object.keys(errors).length && <Alert severity="error" sx={{ gridColumn: '1 / -1' }}>{errorMessage(error)}</Alert>}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={isLoading}>{discount ? 'Save code' : 'Create code'}</Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

export default function DiscountsPage() {
  const { data: discounts, isLoading, error } = useGetDiscountsQuery();
  const { data: config } = useGetPaymentConfigQuery();
  const [deleteDiscount, { isLoading: deleting, error: deleteError, reset }] = useDeleteDiscountMutation();
  const [editing, setEditing] = useState(null); // null: closed, {}: new, discount: edit
  const [toDelete, setToDelete] = useState(null);
  const [toast, showToast] = useToast();
  const currency = config?.currency ?? 'usd';

  const confirmDelete = async () => {
    const result = await deleteDiscount(toDelete.id);
    if (!result.error) {
      showToast(`${toDelete.code} deleted`);
      setToDelete(null);
    }
  };

  return (
    <>
      <PageHeader title="Discount codes"
        description="Codes customers enter at checkout, for card and cash on delivery orders. A code takes money off the items only, never delivery or fees. Cancelled orders give their use back."
        actions={<Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing({})}>New code</Button>} />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{errorMessage(error)}</Alert>}
      <Paper variant="outlined">
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Code</TableCell>
                <TableCell>Offer</TableCell>
                <TableCell>Uses</TableCell>
                <TableCell>Last day</TableCell>
                <TableCell>Status</TableCell>
                <TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {discounts?.map((d) => {
                const s = status(d);
                return (
                  <TableRow key={d.id}>
                    <TableCell>
                      <Typography variant="body2" sx={{ fontWeight: 700, letterSpacing: '0.02em' }}>{d.code}</Typography>
                      {d.description && <Typography variant="body2" sx={{ color: 'text.secondary' }}>{d.description}</Typography>}
                    </TableCell>
                    <TableCell>
                      {d.label}
                      {d.oncePerCustomer && <Typography variant="body2" sx={{ color: 'text.secondary' }}>Once per customer</Typography>}
                    </TableCell>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{d.uses}{d.usageLimit != null ? ` of ${d.usageLimit}` : ''}</TableCell>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{d.expiresAt ? shortDate(d.expiresAt) : 'No end'}</TableCell>
                    <TableCell><Typography variant="body2" sx={{ color: s.color, fontWeight: 600 }}>{s.label}</Typography></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setEditing(d)}>Edit</Button>
                      <Button size="small" color="error" onClick={() => { reset(); setToDelete(d); }}>Delete</Button>
                    </TableCell>
                  </TableRow>
                );
              })}
              {!isLoading && discounts?.length === 0 && (
                <TableRow>
                  <TableCell colSpan={6} sx={{ py: 5, textAlign: 'center', color: 'text.secondary' }}>
                    No codes yet. Create one to run a sale or thank a returning customer.
                  </TableCell>
                </TableRow>
              )}
            </TableBody>
          </Table>
        </TableContainer>
      </Paper>
      {editing && (
        <DiscountForm discount={editing.id ? editing : null} currency={currency} onClose={() => setEditing(null)}
          onSaved={(d) => { setEditing(null); showToast(`${d.code} saved`); }} />
      )}
      <ConfirmDialog open={Boolean(toDelete)} title={`Delete ${toDelete?.code}?`} confirmLabel="Delete code" busy={deleting}
        onConfirm={confirmDelete} onClose={() => setToDelete(null)}>
        Customers can no longer use it. Orders that already used it keep their discount. To stop it for a while instead, switch it off.
        {deleteError && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(deleteError)}</Alert>}
      </ConfirmDialog>
      {toast}
    </>
  );
}
