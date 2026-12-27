import { Controller, useFieldArray, useWatch } from 'react-hook-form';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import IconButton from '@mui/material/IconButton';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import AddIcon from '@mui/icons-material/Add';
import DeleteOutlined from '@mui/icons-material/DeleteOutlined';

const QUICK_SIZES = ['XS', 'S', 'M', 'L', 'XL'];
const same = (a, b) => (a ?? '').trim().toLowerCase() === (b ?? '').trim().toLowerCase();

/**
 * Colour/size rows, each with its own stock. Leave it empty for a product sold as one item. sold: past sales per
 * variant id, shown so the admin knows what they are removing.
 */
export default function VariantsEditor({ control, server, sold = {} }) {
  const { fields, append, remove } = useFieldArray({ control, name: 'variants', keyName: 'rowKey' });
  const rows = useWatch({ control, name: 'variants' }) ?? [];
  const lastColor = rows.at(-1)?.color?.trim() ?? '';

  const addSizes = () => {
    QUICK_SIZES.filter((size) => !rows.some((r) => same(r.size, size) && same(r.color, lastColor)))
      .forEach((size) => append({ id: null, color: lastColor, size, stock: '0' }, { shouldFocus: false }));
  };

  return (
    <Box>
      <Typography variant="h6">Sizes and colours</Typography>
      <Typography variant="body2" sx={{ color: 'text.secondary', mb: 2 }}>
        {fields.length
          ? 'Each row has its own stock. Shoppers choose one before adding to their bag; sold-out rows stay visible but cannot be chosen.'
          : 'Sold as one item. Add rows if it comes in sizes or colours.'}
      </Typography>
      {fields.map((field, index) => {
        const rowError = server[`variants[${index}]`] ?? server[`variants[${index}].stock`]
          ?? server[`variants[${index}].color`] ?? server[`variants[${index}].size`];
        return (
          <Box key={field.rowKey} sx={{ mb: 1.5 }}>
            <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', sm: '1.4fr 1fr 0.8fr auto' }, gap: 1.5, alignItems: 'start' }}>
              <Controller name={`variants.${index}.color`} control={control}
                rules={{ maxLength: { value: 30, message: 'At most 30 characters' } }}
                render={({ field: f, fieldState }) => (
                  <TextField {...f} size="small" label="Colour" placeholder="Black" error={Boolean(fieldState.error)} helperText={fieldState.error?.message} />
                )} />
              <Controller name={`variants.${index}.size`} control={control}
                rules={{
                  maxLength: { value: 20, message: 'At most 20 characters' },
                  validate: (v, all) => Boolean(v?.trim() || all.variants[index]?.color?.trim()) || 'Enter a colour or a size',
                }}
                render={({ field: f, fieldState }) => (
                  <TextField {...f} size="small" label="Size" placeholder="M" error={Boolean(fieldState.error)} helperText={fieldState.error?.message} />
                )} />
              <Controller name={`variants.${index}.stock`} control={control}
                rules={{ required: 'Required', validate: (v) => /^\d+$/.test(String(v)) || 'Whole number' }}
                render={({ field: f, fieldState }) => (
                  <TextField {...f} size="small" label="Stock" inputMode="numeric" error={Boolean(fieldState.error)} helperText={fieldState.error?.message} />
                )} />
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, gridColumn: { xs: '1 / -1', sm: 'auto' }, justifyContent: 'flex-end' }}>
                {field.id && sold[field.id] > 0 && (
                  <Typography variant="body2" sx={{ color: 'text.secondary', whiteSpace: 'nowrap' }}>{sold[field.id]} sold</Typography>
                )}
                <IconButton aria-label={`Remove ${[rows[index]?.color, rows[index]?.size].filter(Boolean).join(' ') || 'row'}`} onClick={() => remove(index)}>
                  <DeleteOutlined />
                </IconButton>
              </Box>
            </Box>
            {rowError && <Typography variant="body2" role="alert" sx={{ color: 'error.main', mt: 0.5 }}>{rowError}</Typography>}
          </Box>
        );
      })}
      {server.variants && !Object.keys(server).some((k) => k.startsWith('variants[')) && (
        <Typography variant="body2" role="alert" sx={{ color: 'error.main', mb: 1 }}>{server.variants}</Typography>
      )}
      <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
        <Button startIcon={<AddIcon />} onClick={() => append({ id: null, color: lastColor, size: '', stock: '0' })}>Add row</Button>
        <Button onClick={addSizes}>{lastColor ? `Add XS–XL in ${lastColor}` : 'Add sizes XS–XL'}</Button>
      </Box>
    </Box>
  );
}
