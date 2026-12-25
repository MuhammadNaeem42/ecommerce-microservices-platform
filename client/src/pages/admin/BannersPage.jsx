import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import FormControlLabel from '@mui/material/FormControlLabel';
import Paper from '@mui/material/Paper';
import Switch from '@mui/material/Switch';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import Add from '@mui/icons-material/Add';
import ViewCarouselOutlined from '@mui/icons-material/ViewCarouselOutlined';
import { useDeleteBannerMutation, useGetBannersQuery, useSaveBannerMutation } from '../../api/catalogApi';
import { errorMessage, fieldErrors } from '../../api/api';
import EmptyState from '../../components/EmptyState';
import ProductImage from '../../components/ProductImage';
import ImageUploader from './ImageUploader';
import { ConfirmDialog, PageHeader } from './common';
import { useToast } from './helpers';

function BannerDialog({ banner, onClose, onSaved }) {
  const [save, { error, isLoading }] = useSaveBannerMutation();
  const { control, handleSubmit } = useForm({
    defaultValues: {
      title: banner?.title ?? '', subtitle: banner?.subtitle ?? '', imageUrl: banner?.imageUrl ?? null,
      linkUrl: banner?.linkUrl ?? '', position: banner?.position ?? 0, active: banner?.active ?? true,
    },
  });
  const server = fieldErrors(error);
  const onSubmit = async (v) => {
    const body = {
      ...v,
      title: v.title.trim() || null, subtitle: v.subtitle.trim() || null, linkUrl: v.linkUrl.trim() || null,
      position: Number(v.position) || 0,
    };
    const result = await save({ id: banner?.id, body });
    if (!result.error) onSaved(banner ? 'Banner saved' : 'Banner added');
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="md" fullWidth>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)}>
        <DialogTitle>{banner ? 'Edit banner' : 'Add banner'}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2.5, pt: '8px !important' }}>
          {error && error.status !== 400 && <Alert severity="error">{errorMessage(error)}</Alert>}
          <Controller name="imageUrl" control={control} rules={{ required: 'Add an image' }}
            render={({ field, fieldState }) => (
              <ImageUploader label="Image (wide, at least 1600 × 600 looks best)" max={1} ratio="16 / 6"
                value={field.value ? [field.value] : []} onChange={(urls) => field.onChange(urls[0] ?? null)}
                error={fieldState.error?.message ?? server.imageUrl} />
            )} />
          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
            <Controller name="title" control={control} rules={{ maxLength: { value: 120, message: 'At most 120 characters' } }}
              render={({ field, fieldState }) => <TextField {...field} label="Headline (optional)" error={Boolean(fieldState.error || server.title)} helperText={fieldState.error?.message ?? server.title} />} />
            <Controller name="subtitle" control={control} rules={{ maxLength: { value: 200, message: 'At most 200 characters' } }}
              render={({ field, fieldState }) => <TextField {...field} label="Text (optional)" error={Boolean(fieldState.error || server.subtitle)} helperText={fieldState.error?.message ?? server.subtitle} />} />
          </Box>
          <Controller name="linkUrl" control={control}
            rules={{ validate: (v) => !v.trim() || /^(\/(?!\/)|https?:\/\/)/i.test(v.trim()) || 'Start with / for a store page or https:// for another site' }}
            render={({ field, fieldState }) => (
              <TextField {...field} label="Link (optional)" placeholder="/products?category=jeans"
                error={Boolean(fieldState.error || server.linkUrl)}
                helperText={fieldState.error?.message ?? server.linkUrl ?? 'Tip: open a filtered product list in the store and copy the part of the address after the domain.'} />
            )} />
          <Box sx={{ display: 'flex', gap: 3, alignItems: 'center', flexWrap: 'wrap' }}>
            <Controller name="position" control={control}
              render={({ field }) => <TextField {...field} label="Position" type="number" sx={{ width: 140 }} helperText="Lower comes first." />} />
            <Controller name="active" control={control}
              render={({ field }) => (
                <FormControlLabel control={<Switch checked={field.value} onChange={(e) => field.onChange(e.target.checked)} />}
                  label={field.value ? 'Showing on the home page' : 'Hidden'} />
              )} />
          </Box>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={isLoading}>{banner ? 'Save' : 'Add banner'}</Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

export default function BannersPage() {
  const { data: banners = [], isLoading, error } = useGetBannersQuery();
  const [remove, { isLoading: deleting, error: deleteError, reset }] = useDeleteBannerMutation();
  const [editing, setEditing] = useState(null);
  const [deletingBanner, setDeletingBanner] = useState(null);
  const [toast, showToast] = useToast();

  const confirmDelete = async () => {
    const result = await remove(deletingBanner.id);
    if (!result.error) {
      setDeletingBanner(null);
      showToast('Banner deleted');
    }
  };

  return (
    <>
      <PageHeader title="Homepage" description="Banners rotate at the top of the home page. Featured categories and brands are chosen in Catalog setup."
        actions={<Button variant="contained" startIcon={<Add />} onClick={() => setEditing('new')}>Add banner</Button>} />
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {!isLoading && banners.length === 0 && (
        <EmptyState icon={<ViewCarouselOutlined />} title="No banners"
          action={<Button variant="contained" onClick={() => setEditing('new')}>Add a banner</Button>}>
          Without banners the home page opens with the store name. Banners are a good place for a new collection or a sale.
        </EmptyState>
      )}
      <Box sx={{ display: 'grid', gap: 2 }}>
        {banners.map((b) => (
          <Paper key={b.id} variant="outlined" sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '280px 1fr auto' }, gap: 2, p: 2, alignItems: 'center', opacity: b.active ? 1 : 0.65 }}>
            <ProductImage src={b.imageUrl} alt="" ratio="16 / 6" sx={{ borderRadius: 1 }} />
            <Box sx={{ minWidth: 0 }}>
              <Typography variant="h5" component="p">{b.title || 'No headline'}</Typography>
              {b.subtitle && <Typography sx={{ color: 'text.secondary' }}>{b.subtitle}</Typography>}
              <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>
                {b.active ? 'Showing' : 'Hidden'}, position {b.position}{b.linkUrl ? `, links to ${b.linkUrl}` : ', no link'}
              </Typography>
            </Box>
            <Box sx={{ display: 'flex', gap: 1 }}>
              <Button onClick={() => setEditing(b)}>Edit</Button>
              <Button color="error" onClick={() => { reset(); setDeletingBanner(b); }}>Delete</Button>
            </Box>
          </Paper>
        ))}
      </Box>
      {editing && (
        <BannerDialog banner={editing === 'new' ? null : editing} onClose={() => setEditing(null)}
          onSaved={(m) => { setEditing(null); showToast(m); }} />
      )}
      <ConfirmDialog open={Boolean(deletingBanner)} title="Delete this banner?" confirmLabel="Delete banner" busy={deleting}
        onConfirm={confirmDelete} onClose={() => setDeletingBanner(null)}>
        To keep it for later, hide it instead.
        {deleteError && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(deleteError)}</Alert>}
      </ConfirmDialog>
      {toast}
    </>
  );
}
