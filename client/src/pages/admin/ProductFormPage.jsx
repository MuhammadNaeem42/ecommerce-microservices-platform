import { useEffect, useState } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router';
import { Controller, useForm, useWatch } from 'react-hook-form';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import FormControlLabel from '@mui/material/FormControlLabel';
import InputAdornment from '@mui/material/InputAdornment';
import Link from '@mui/material/Link';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Skeleton from '@mui/material/Skeleton';
import Switch from '@mui/material/Switch';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import {
  useDeleteProductMutation, useGetAdminProductQuery, useGetTaxonomyQuery, useSaveProductMutation,
} from '../../api/catalogApi';
import { errorMessage, fieldErrors } from '../../api/api';
import { dateTime } from '../../utils/format';
import ImageUploader from './ImageUploader';
import VariantsEditor from './VariantsEditor';
import { ConfirmDialog, PageHeader } from './common';
import { useToast } from './helpers';

/** Shoppers who asked to be emailed when it (or one of its sizes) is back in stock. */
const waiting = (n) => (n ? ` ${n} ${n === 1 ? 'shopper is' : 'shoppers are'} waiting to be emailed when it's back in stock.` : '');

const EMPTY = { name: '', description: '', brandId: '', departmentId: '', categoryId: '', price: '', stock: '', images: [], active: true, variants: [] };

/** The form's values for a saved product (AdminProductDetail). */
const toForm = (p) => ({
  ...p,
  description: p.description ?? '',
  price: String(p.price),
  stock: String(p.stock),
  variants: (p.variants ?? []).map((v) => ({ id: v.id, color: v.color ?? '', size: v.size ?? '', stock: String(v.stock) })),
});

function TaxonomySelect({ control, name, label, options, serverError }) {
  return (
    <Controller name={name} control={control} rules={{ required: `Choose a ${label.toLowerCase()}` }}
      render={({ field, fieldState }) => (
        <TextField {...field} select fullWidth label={label} error={Boolean(fieldState.error || serverError)}
          helperText={fieldState.error?.message ?? serverError}>
          {options.map((o) => <MenuItem key={o.id} value={o.id}>{o.name}</MenuItem>)}
        </TextField>
      )} />
  );
}

export default function ProductFormPage() {
  const { id } = useParams();
  const editing = Boolean(id);
  const navigate = useNavigate();
  const { data: product, isLoading, error: loadError } = useGetAdminProductQuery(id, { skip: !editing });
  const { data: departments = [] } = useGetTaxonomyQuery('departments');
  const { data: categories = [] } = useGetTaxonomyQuery('categories');
  const { data: brands = [] } = useGetTaxonomyQuery('brands');
  const [save, { error: saveError, isLoading: saving }] = useSaveProductMutation();
  const [remove, { isLoading: deleting, error: deleteError }] = useDeleteProductMutation();
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [toast, showToast] = useToast();

  const { control, handleSubmit, reset, formState: { isDirty } } = useForm({ defaultValues: EMPTY });
  useEffect(() => {
    if (product) reset(toForm(product));
  }, [product, reset]);
  const variantRows = useWatch({ control, name: 'variants' }) ?? [];
  const hasVariants = variantRows.length > 0;
  const variantTotal = variantRows.reduce((n, v) => n + (Number.parseInt(v.stock, 10) || 0), 0);
  const soldByVariant = Object.fromEntries((product?.variants ?? []).map((v) => [v.id, v.soldCount]));

  const server = fieldErrors(saveError);

  const onSubmit = async (values) => {
    const variants = values.variants.map((v) => ({
      id: v.id ?? null, color: v.color.trim() || null, size: v.size.trim() || null, stock: Number(v.stock),
    }));
    const body = {
      ...values,
      name: values.name.trim(),
      description: values.description.trim() || null,
      price: Number(values.price),
      stock: variants.length ? variants.reduce((n, v) => n + v.stock, 0) : Number(values.stock),
      variants,
    };
    const result = await save({ id, body });
    if (result.error) return;
    if (editing) {
      reset(toForm(result.data)); // new rows now have ids, so the next save updates them instead of re-adding
      showToast('Product saved');
    } else {
      navigate(`/admin/products/${result.data.id}`, { replace: true });
    }
  };

  const onDelete = async () => {
    const result = await remove(Number(id));
    if (!result.error) navigate('/admin/products', { replace: true });
  };

  if (editing && isLoading) return <Skeleton variant="rectangular" height={480} />;
  if (loadError) return <Alert severity="error">{loadError.status === 404 ? 'This product no longer exists.' : errorMessage(loadError)}</Alert>;

  return (
    <>
      <Button component={RouterLink} to="/admin/products" sx={{ ml: -1, mb: 1 }}>All products</Button>
      <PageHeader
        title={editing ? product?.name : 'Add product'}
        description={editing && product ? `Created ${dateTime(product.createdAt)}. ${product.soldCount} sold.${waiting(product.waitingForStock)}` : 'Shoppers see it as soon as you save, unless you hide it.'}
        actions={editing && <Button color="error" onClick={() => setConfirmDelete(true)}>Delete</Button>}
      />
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)}
        sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', lg: '1fr 340px' }, gap: 3, alignItems: 'start' }}>
        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" sx={{ p: 3, display: 'grid', gap: 2.5 }}>
            <Controller name="name" control={control} rules={{ required: 'Name is required', maxLength: { value: 200, message: 'At most 200 characters' } }}
              render={({ field, fieldState }) => (
                <TextField {...field} label="Name" fullWidth error={Boolean(fieldState.error || server.name)} helperText={fieldState.error?.message ?? server.name} />
              )} />
            <Controller name="description" control={control} rules={{ maxLength: { value: 5000, message: 'At most 5000 characters' } }}
              render={({ field, fieldState }) => (
                <TextField {...field} label="Description" fullWidth multiline minRows={5}
                  error={Boolean(fieldState.error || server.description)}
                  helperText={fieldState.error?.message ?? server.description ?? 'Materials, fit, care. Line breaks are kept.'} />
              )} />
          </Paper>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <Controller name="images" control={control} rules={{ validate: (v) => v.length > 0 || 'Add at least one image' }}
              render={({ field, fieldState }) => (
                <ImageUploader value={field.value} onChange={field.onChange} error={fieldState.error?.message ?? server.images} />
              )} />
          </Paper>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <VariantsEditor control={control} server={server} sold={soldByVariant} />
          </Paper>
        </Box>

        <Box sx={{ display: 'grid', gap: 3 }}>
          <Paper variant="outlined" sx={{ p: 3, display: 'grid', gap: 2.5 }}>
            <Controller name="active" control={control}
              render={({ field }) => (
                <FormControlLabel control={<Switch checked={field.value} onChange={(e) => field.onChange(e.target.checked)} />}
                  label={field.value ? 'For sale' : 'Hidden from the store'} />
              )} />
            <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 2 }}>
              <Controller name="price" control={control}
                rules={{ required: 'Price is required', validate: (v) => (Number(v) >= 0.01 && /^\d+(\.\d{1,2})?$/.test(v)) || 'Enter a price like 49.99' }}
                render={({ field, fieldState }) => (
                  <TextField {...field} label="Price" inputMode="decimal" error={Boolean(fieldState.error || server.price)} helperText={fieldState.error?.message ?? server.price}
                    slotProps={{ input: { startAdornment: <InputAdornment position="start">$</InputAdornment> } }} />
                )} />
              {hasVariants ? (
                <TextField label="In stock" value={variantTotal} disabled helperText="Total of the sizes and colours" />
              ) : (
                <Controller name="stock" control={control}
                  rules={{ required: 'Stock is required', validate: (v) => /^\d+$/.test(String(v)) || 'Whole number, 0 or more' }}
                  render={({ field, fieldState }) => (
                    <TextField {...field} label="In stock" inputMode="numeric" error={Boolean(fieldState.error || server.stock)} helperText={fieldState.error?.message ?? server.stock} />
                  )} />
              )}
            </Box>
          </Paper>
          <Paper variant="outlined" sx={{ p: 3, display: 'grid', gap: 2.5 }}>
            <TaxonomySelect control={control} name="departmentId" label="Department" options={departments} serverError={server.departmentId} />
            <TaxonomySelect control={control} name="categoryId" label="Category" options={categories} serverError={server.categoryId} />
            <TaxonomySelect control={control} name="brandId" label="Brand" options={brands} serverError={server.brandId} />
            <Typography variant="body2" sx={{ color: 'text.secondary' }}>
              Missing one? Add it in <Link component={RouterLink} to="/admin/catalog">Catalog setup</Link>.
            </Typography>
          </Paper>
          {saveError && saveError.status !== 400 && <Alert severity="error">{errorMessage(saveError)}</Alert>}
          {saveError?.status === 400 && <Alert severity="error">Fix the highlighted fields, then save again.</Alert>}
          <Button type="submit" variant="contained" size="large" disabled={saving || (editing && !isDirty)}>
            {saving ? 'Saving…' : editing ? 'Save changes' : 'Add product'}
          </Button>
        </Box>
      </Box>

      <ConfirmDialog open={confirmDelete} title="Delete this product?" confirmLabel="Delete product" busy={deleting}
        onConfirm={onDelete} onClose={() => setConfirmDelete(false)}>
        It disappears from the store and from shoppers' bags. Past orders keep their copy of it. To stop selling it for now, hide it instead.
        {deleteError && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(deleteError)}</Alert>}
      </ConfirmDialog>
      {toast}
    </>
  );
}
