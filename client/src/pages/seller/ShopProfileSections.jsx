import { useRef, useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Chip from '@mui/material/Chip';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { errorMessage, fieldErrors } from '../../api/api';
import {
  DOCUMENT_KINDS, VERIFICATION, useDeleteShopDocumentMutation, useEndHolidayMutation, useSaveShopProfileMutation,
  useStartHolidayMutation, useSubmitVerificationMutation, useUploadShopDocumentMutation,
} from '../../api/sellerApi';
import ShopDocuments from '../../components/ShopDocuments';
import { shortDate } from '../../utils/format';
import ImageUploader from '../admin/ImageUploader';

const longDate = (day) => new Intl.DateTimeFormat('en-US', { dateStyle: 'long', timeZone: 'UTC' }).format(new Date(`${day}T00:00:00Z`));
const tomorrow = () => {
  const d = new Date();
  d.setDate(d.getDate() + 1);
  return d.toISOString().slice(0, 10);
};

/** The shop page's logo, banner and policies. */
export function ShopPageSettings({ shop, onSaved }) {
  const [form, setForm] = useState({
    logoUrl: shop.logoUrl ?? null, bannerUrl: shop.bannerUrl ?? null,
    shippingPolicy: shop.shippingPolicy ?? '', returnPolicy: shop.returnPolicy ?? '',
  });
  const [save, { isLoading, error }] = useSaveShopProfileMutation();
  const server = fieldErrors(error);
  const open = shop.status === 'APPROVED';
  const set = (name) => (value) => setForm((f) => ({ ...f, [name]: value }));
  const submit = async (e) => {
    e.preventDefault();
    const result = await save(form);
    if (!result.error) onSaved('Shop page saved');
  };
  return (
    <Paper variant="outlined" component="form" noValidate onSubmit={submit} aria-labelledby="page-heading" sx={{ p: 3, display: 'grid', gap: 2.5 }}>
      <Box>
        <Typography id="page-heading" variant="h4" component="h2">Your shop page</Typography>
        <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>
          Your logo, a banner across the top and your policies, so shoppers know how you send and take back orders.
        </Typography>
      </Box>
      {!open && <Alert severity="info">You can add a logo and banner once your shop is open.</Alert>}
      <Box sx={{ display: 'grid', gap: 3, pointerEvents: open ? 'auto' : 'none', opacity: open ? 1 : 0.5 }}>
        <ImageUploader seller label="Logo" max={1} ratio="1 / 1" columns="repeat(2, 120px)" value={form.logoUrl ? [form.logoUrl] : []}
          onChange={(urls) => set('logoUrl')(urls[0] ?? null)} error={server.logoUrl} />
        <ImageUploader seller label="Banner" max={1} ratio="5 / 1" columns="minmax(0, 1fr)" value={form.bannerUrl ? [form.bannerUrl] : []}
          onChange={(urls) => set('bannerUrl')(urls[0] ?? null)} error={server.bannerUrl} />
      </Box>
      <TextField label="Shipping policy" multiline minRows={3} value={form.shippingPolicy} onChange={(e) => set('shippingPolicy')(e.target.value)}
        placeholder="For example: orders leave within 2 working days, by TCS or Leopards."
        error={Boolean(server.shippingPolicy)} helperText={server.shippingPolicy ?? `${form.shippingPolicy.length} / 2000`}
        slotProps={{ htmlInput: { maxLength: 2000 } }} />
      <TextField label="Return policy" multiline minRows={3} value={form.returnPolicy} onChange={(e) => set('returnPolicy')(e.target.value)}
        placeholder="For example: unused items can come back within 14 days of delivery."
        error={Boolean(server.returnPolicy)} helperText={server.returnPolicy ?? `${form.returnPolicy.length} / 2000`}
        slotProps={{ htmlInput: { maxLength: 2000 } }} />
      {error && !Object.keys(server).length && <Alert severity="error">{errorMessage(error)}</Alert>}
      <Button type="submit" variant="contained" disabled={isLoading} sx={{ justifySelf: 'start' }}>
        {isLoading ? 'Saving…' : 'Save shop page'}
      </Button>
    </Paper>
  );
}

/** Holiday mode: the shop's products are hidden until the seller is back. */
export function HolidaySettings({ shop, onSaved }) {
  const [backOn, setBackOn] = useState(shop.holidayBackOn ?? '');
  const [message, setMessage] = useState(shop.holidayMessage ?? '');
  const [start, startState] = useStartHolidayMutation();
  const [end, endState] = useEndHolidayMutation();
  const server = fieldErrors(startState.error);
  if (shop.status !== 'APPROVED') return null;
  const submit = async (e) => {
    e.preventDefault();
    const result = await start({ backOn: backOn || null, message: message.trim() || null });
    if (!result.error) onSaved(shop.onHoliday ? 'Holiday updated' : 'Your shop is on holiday');
  };
  return (
    <Paper variant="outlined" component="form" noValidate onSubmit={submit} aria-labelledby="holiday-heading" sx={{ p: 3, display: 'grid', gap: 2 }}>
      <Box>
        <Typography id="holiday-heading" variant="h4" component="h2">Holiday mode</Typography>
        <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>
          Away for a while? Your products are hidden from shoppers until you are back, and your shop page says when.
          Orders already placed still need sending, and you can keep changing your products.
        </Typography>
      </Box>
      {shop.onHoliday && (
        <Alert severity="warning" action={(
          <Button color="inherit" size="small" disabled={endState.isLoading}
            onClick={async () => { if (!(await end()).error) onSaved('Welcome back: your products are on sale again'); }}>
            I&apos;m back
          </Button>
        )}>
          Your shop is on holiday{shop.holidayBackOn ? ` until ${longDate(shop.holidayBackOn)}: it opens again that day` : ' until you say you are back'}.
        </Alert>
      )}
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '200px 1fr' } }}>
        <TextField type="date" label="Back on (optional)" value={backOn} onChange={(e) => setBackOn(e.target.value)}
          slotProps={{ inputLabel: { shrink: true }, htmlInput: { min: tomorrow() } }}
          error={Boolean(server.backOn)} helperText={server.backOn ?? 'Opens again by itself'} />
        <TextField label="Message to shoppers (optional)" value={message} onChange={(e) => setMessage(e.target.value)}
          placeholder="Back after Eid. Thank you for waiting!" slotProps={{ htmlInput: { maxLength: 300 } }}
          helperText={`${message.length} / 300`} />
      </Box>
      {startState.error && !server.backOn && <Alert severity="error">{errorMessage(startState.error)}</Alert>}
      {endState.error && <Alert severity="error">{errorMessage(endState.error)}</Alert>}
      <Button type="submit" variant={shop.onHoliday ? 'outlined' : 'contained'} disabled={startState.isLoading} sx={{ justifySelf: 'start' }}>
        {startState.isLoading ? 'Saving…' : shop.onHoliday ? 'Update holiday' : 'Go on holiday'}
      </Button>
    </Paper>
  );
}

/** Identity documents: checked by the store, for the Verified badge and payouts. */
export function VerificationSettings({ shop, onSaved }) {
  const v = shop.verification ?? { status: 'NONE', documents: [] };
  const [kind, setKind] = useState('IDENTITY');
  const input = useRef(null);
  const [upload, uploadState] = useUploadShopDocumentMutation();
  const [remove, removeState] = useDeleteShopDocumentMutation();
  const [submit, submitState] = useSubmitVerificationMutation();
  const editable = v.status === 'NONE' || v.status === 'REJECTED';
  const hasIdentity = v.documents.some((d) => d.kind === 'IDENTITY');
  const status = VERIFICATION[v.status];
  const error = uploadState.error ?? removeState.error ?? submitState.error;
  const choose = async (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    const result = await upload({ file, kind });
    if (!result.error) onSaved(`${file.name} added`);
  };
  return (
    <Paper variant="outlined" component="section" aria-labelledby="verification-heading" sx={{ p: 3, display: 'grid', gap: 2 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1, flexWrap: 'wrap' }}>
        <Typography id="verification-heading" variant="h4" component="h2">Verification</Typography>
        <Chip size="small" label={status.label} color={status.color} />
      </Box>
      <Typography variant="body2" sx={{ color: 'text.secondary' }}>
        The store checks who runs each shop. Verified shops get a badge on their page and can be paid out. Your documents
        are private: only you and the store&apos;s admins can open them.
      </Typography>
      {v.status === 'VERIFIED' && <Alert severity="success">Your shop was verified {shortDate(v.decidedAt)}.</Alert>}
      {v.status === 'SUBMITTED' && <Alert severity="info">The store is checking your documents. You&apos;ll get an email when it has.</Alert>}
      {v.status === 'REJECTED' && (
        <Alert severity="error">The store couldn&apos;t verify your shop{v.note ? `: ${v.note}` : ''}. Fix your documents, then send them again.</Alert>
      )}
      <ShopDocuments documents={v.documents} path={(d) => `seller/sellers/me/documents/${d.id}/file`}
        onRemove={editable ? async (d) => { if (!(await remove(d.id)).error) onSaved(`${d.name} removed`); } : undefined}
        busy={removeState.isLoading} />
      {editable && (
        <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1.5, alignItems: 'center' }}>
          <TextField select size="small" label="Document" value={kind} onChange={(e) => setKind(e.target.value)} sx={{ minWidth: 260 }}>
            {Object.entries(DOCUMENT_KINDS).map(([k, label]) => <MenuItem key={k} value={k}>{label}</MenuItem>)}
          </TextField>
          <input ref={input} type="file" accept="application/pdf,image/jpeg,image/png" hidden onChange={choose} aria-label="Document file" />
          <Button variant="outlined" onClick={() => input.current?.click()} disabled={uploadState.isLoading || v.documents.length >= 6}>
            {uploadState.isLoading ? 'Uploading…' : 'Add a file'}
          </Button>
          <Typography variant="body2" sx={{ color: 'text.secondary' }}>PDF, JPEG or PNG, up to 10 MB.</Typography>
        </Box>
      )}
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {editable && (
        <Box>
          <Button variant="contained" disabled={!hasIdentity || submitState.isLoading}
            onClick={async () => { if (!(await submit()).error) onSaved('Documents sent to the store'); }}>
            {submitState.isLoading ? 'Sending…' : 'Send for checking'}
          </Button>
          {!hasIdentity && <Typography variant="body2" sx={{ color: 'text.secondary', mt: 1 }}>Add an identity document first.</Typography>}
        </Box>
      )}
    </Paper>
  );
}
