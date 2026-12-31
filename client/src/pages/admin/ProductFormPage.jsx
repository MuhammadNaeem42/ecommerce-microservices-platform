import { useEffect, useMemo, useState } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router';
import { Controller, useForm, useWatch } from 'react-hook-form';
import Alert from '@mui/material/Alert';
import Autocomplete from '@mui/material/Autocomplete';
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
  // a product hidden only because its shop is on holiday: "For sale" is whether it comes back then
  active: p.active || Boolean(p.seller?.onHoliday && p.seller?.pausedWithShop),
  description: p.description ?? '',
  price: String(p.price),
  stock: String(p.stock),
  variants: (p.variants ?? []).map((v) => ({ id: v.id, color: v.color ?? '', size: v.size ?? '', stock: String(v.stock) })),
});

function TaxonomySelect({ control, name, label, options, serverError, help, disabled }) {
  return (
    <Controller name={name} control={control} rules={{ required: `Choose a ${label.toLowerCase()}` }}
      render={({ field, fieldState }) => (
        <TextField {...field} select fullWidth label={label} error={Boolean(fieldState.error || serverError)} disabled={disabled}
          helperText={fieldState.error?.message ?? serverError ?? help}>
          {options.map((o) => <MenuItem key={o.id} value={o.id}>{o.name}</MenuItem>)}
        </TextField>
      )} />
  );
}

/** Categories offered under a department: those of that department, and those of every department. */
const categoriesOf = (categories, departmentId) => (departmentId === '' || departmentId == null ? []
  : categories.filter((c) => !c.departmentIds?.length || c.departmentIds.includes(Number(departmentId))));

/** A brand of the store's, or (typed) a new one: saved with the product. brandId holds an id or the typed name. */
function BrandField({ control, brands, serverError }) {
  return (
    <Controller name="brandId" control={control}
      rules={{ validate: (v) => (typeof v === 'number' || (typeof v === 'string' && v.trim() !== '')) || 'Choose a brand, or type a new one' }}
      render={({ field, fieldState }) => {
        const value = typeof field.value === 'number' ? brands.find((b) => b.id === field.value) ?? null : field.value || null;
        // a store brand of that name (any case) is that brand; anything else is a new one
        const byName = (text) => brands.find((b) => b.name.toLowerCase() === text.trim().toLowerCase())?.id ?? text;
        return (
          <Autocomplete freeSolo autoSelect options={brands} value={value}
            getOptionLabel={(o) => (typeof o === 'string' ? o : o.name)}
            isOptionEqualToValue={(o, v) => typeof v !== 'string' && o.id === v.id}
            onChange={(_e, v) => field.onChange(v == null ? '' : typeof v === 'string' ? byName(v) : v.id)}
            // what is typed counts at once, so saving straight after typing a new brand keeps it
            onInputChange={(_e, text, reason) => { if (reason === 'input') field.onChange(byName(text)); }}
            onBlur={field.onBlur}
            renderInput={(params) => (
              <TextField {...params} label="Brand" inputRef={field.ref} error={Boolean(fieldState.error || serverError)}
                helperText={fieldState.error?.message ?? serverError ?? 'Pick one, or type a new brand: it is added when you save.'} />
            )} />
        );
      }} />
  );
}

/** The store's admins: any product. A marketplace seller's product says whose it is. */
export default function ProductFormPage() {
  const { id } = useParams();
  const query = useGetAdminProductQuery(id, { skip: !id });
  const { data: departments = [] } = useGetTaxonomyQuery('departments');
  const { data: categories = [] } = useGetTaxonomyQuery('categories');
  const { data: brands = [] } = useGetTaxonomyQuery('brands');
  const saving = useSaveProductMutation();
  const deleting = useDeleteProductMutation();
  const seller = query.data?.seller;
  return (
    <ProductForm id={id} query={query} choices={{ departments, categories, brands }} saving={saving} deleting={deleting}
      base="/admin/products" backLabel="All products"
      notice={seller && (
        <Alert severity={seller.open ? 'info' : 'warning'} sx={{ mb: 3 }}
          action={<Button color="inherit" component={RouterLink} to={`/admin/sellers/${seller.id}`}>See shop</Button>}>
          {seller.open
            ? `Sold by ${seller.name}, a marketplace shop. Its seller manages it too.`
            : `${seller.name} is suspended, so this product stays hidden until the shop is reinstated.${seller.pausedWithShop ? ' It goes back on sale then.' : ''}`}
        </Alert>
      )}
      choicesNote={<>Missing one? Add it in <Link component={RouterLink} to="/admin/catalog">Catalog setup</Link>.</>} />
  );
}

/**
 * The product form, for the store's admins and for marketplace sellers. query: the loaded product (when editing);
 * saving and deleting: the mutation hooks' results; base: where the product pages live.
 */
export function ProductForm({ id, query, choices, saving: [save, { error: saveError, isLoading: saving }],
  deleting: [remove, { isLoading: deleting, error: deleteError }], base, backTo = base, backLabel, notice, choicesNote, seller = false }) {
  const editing = Boolean(id);
  const navigate = useNavigate();
  const { data: product, isLoading, error: loadError } = query;
  const { departments, categories, brands } = choices;
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [toast, showToast] = useToast();

  const { control, handleSubmit, reset, setValue, getValues, formState: { isDirty } } = useForm({ defaultValues: EMPTY });
  const departmentId = useWatch({ control, name: 'departmentId' });
  const offered = useMemo(() => categoriesOf(categories, departmentId), [categories, departmentId]);
  // a category that isn't offered under the newly chosen department is cleared
  useEffect(() => {
    const current = getValues('categoryId');
    if (current !== '' && categories.length && !offered.some((c) => c.id === current)) {
      setValue('categoryId', '', { shouldDirty: true });
    }
  }, [departmentId, categories, offered, getValues, setValue]);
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
    const brand = values.brandId;
    const body = {
      ...values,
      brandId: typeof brand === 'number' ? brand : null,
      brandName: typeof brand === 'string' ? brand.trim() : null,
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
      navigate(`${base}/${result.data.id}`, { replace: true });
    }
  };

  const onDelete = async () => {
    const result = await remove(Number(id));
    if (!result.error) navigate(backTo, { replace: true });
  };

  if (editing && isLoading) return <Skeleton variant="rectangular" height={480} />;
  if (loadError) return <Alert severity="error">{loadError.status === 404 ? 'This product no longer exists.' : errorMessage(loadError)}</Alert>;

  return (
    <>
      <Button component={RouterLink} to={backTo} sx={{ ml: -1, mb: 1 }}>{backLabel}</Button>
      <PageHeader
        title={editing ? product?.name : 'Add product'}
        description={editing && product ? `Created ${dateTime(product.createdAt)}. ${product.soldCount} sold.${waiting(product.waitingForStock)}` : 'Shoppers see it as soon as you save, unless you hide it.'}
        actions={editing && <Button color="error" onClick={() => setConfirmDelete(true)}>Delete</Button>}
      />
      {notice}
      {product?.seller?.onHoliday && (
        <Alert severity="info" sx={{ mb: 3 }}>
          {product.seller.name} is on holiday, so this product is hidden until the shop is back. &quot;For sale&quot; says
          whether it goes back on sale then.
        </Alert>
      )}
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
                  helperText={fieldState.error?.message ?? server.description ?? "What it is, what it's made of, how to use or care for it. Line breaks are kept."} />
              )} />
          </Paper>
          <Paper variant="outlined" sx={{ p: 3 }}>
            <Controller name="images" control={control} rules={{ validate: (v) => v.length > 0 || 'Add at least one image' }}
              render={({ field, fieldState }) => (
                <ImageUploader value={field.value} onChange={field.onChange} error={fieldState.error?.message ?? server.images} seller={seller} />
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
            <TaxonomySelect control={control} name="categoryId" label="Category" options={offered} serverError={server.categoryId}
              disabled={departmentId === ''} help={departmentId === '' ? 'Choose a department first.' : undefined} />
            <BrandField control={control} brands={brands} serverError={server.brandId ?? server.brandName} />
            <Typography variant="body2" sx={{ color: 'text.secondary' }}>{choicesNote}</Typography>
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
