import { useState } from 'react';
import { useSearchParams } from 'react-router';
import { Controller, useForm } from 'react-hook-form';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import FormControlLabel from '@mui/material/FormControlLabel';
import IconButton from '@mui/material/IconButton';
import MenuItem from '@mui/material/MenuItem';
import Paper from '@mui/material/Paper';
import Switch from '@mui/material/Switch';
import Tab from '@mui/material/Tab';
import Table from '@mui/material/Table';
import TableBody from '@mui/material/TableBody';
import TableCell from '@mui/material/TableCell';
import TableHead from '@mui/material/TableHead';
import TableRow from '@mui/material/TableRow';
import Tabs from '@mui/material/Tabs';
import TextField from '@mui/material/TextField';
import Tooltip from '@mui/material/Tooltip';
import Typography from '@mui/material/Typography';
import Add from '@mui/icons-material/Add';
import DeleteOutlined from '@mui/icons-material/DeleteOutlined';
import EditOutlined from '@mui/icons-material/EditOutlined';
import StraightenOutlined from '@mui/icons-material/StraightenOutlined';
import { useDeleteTaxonomyMutation, useGetTaxonomyQuery, useSaveSizeGuideMutation, useSaveTaxonomyMutation } from '../../api/catalogApi';
import { errorMessage, fieldErrors } from '../../api/api';
import ProductImage from '../../components/ProductImage';
import SizeGuideTable from '../../components/SizeGuideTable';
import { parseSizeGuide, sizeGuideText } from '../../utils/sizeGuide';
import ImageUploader from './ImageUploader';
import { ConfirmDialog, PageHeader } from './common';
import { srOnly, useToast } from './helpers';

const KINDS = {
  departments: {
    singular: 'department',
    help: 'Top-level sections of the store, shown in the menu bar once something is on sale in them. For example Women, Men, Electronics, Home & Kitchen.',
    featuredHelp: null,
  },
  categories: {
    singular: 'category',
    help: 'Types of product, each under the departments you choose (none: every department). For example Phones under Electronics, Jeans under Women and Men.',
    featuredHelp: 'Featured categories appear on the home page under "Shop by category". Give them an image.',
  },
  brands: {
    singular: 'brand',
    help: 'Who makes the product. Shoppers can filter by brand.',
    featuredHelp: 'Featured brands appear on the home page. Give them an image, such as a logo.',
  },
};

function EntryDialog({ kind, entry, onClose, onSaved }) {
  const config = KINDS[kind];
  const [save, { error, isLoading }] = useSaveTaxonomyMutation();
  const { data: departments = [] } = useGetTaxonomyQuery('departments', { skip: kind !== 'categories' });
  const { control, handleSubmit } = useForm({
    defaultValues: {
      name: entry?.name ?? '', imageUrl: entry?.imageUrl ?? null, featured: entry?.featured ?? false, position: entry?.position ?? 0,
      ...(kind === 'categories' && { departmentIds: entry?.departmentIds ?? [] }),
    },
  });
  const server = fieldErrors(error);
  const onSubmit = async (values) => {
    const result = await save({ kind, id: entry?.id, body: { ...values, name: values.name.trim(), position: Number(values.position) || 0 } });
    if (!result.error) onSaved(entry ? `${values.name.trim()} saved` : `${values.name.trim()} added`);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="sm" fullWidth>
      <Box component="form" noValidate onSubmit={handleSubmit(onSubmit)}>
        <DialogTitle>{entry ? `Edit ${entry.name}` : `Add ${config.singular}`}</DialogTitle>
        <DialogContent sx={{ display: 'grid', gap: 2.5, pt: '8px !important' }}>
          {error && error.status !== 400 && <Alert severity="error">{errorMessage(error)}</Alert>}
          <Controller name="name" control={control} rules={{ required: 'Name is required', maxLength: { value: 80, message: 'At most 80 characters' } }}
            render={({ field, fieldState }) => (
              <TextField {...field} label="Name" autoFocus fullWidth error={Boolean(fieldState.error || server.name)}
                helperText={fieldState.error?.message ?? server.name ?? 'Shown to shoppers. The web address is made from it.'} />
            )} />
          {kind === 'categories' && (
            <Controller name="departmentIds" control={control}
              render={({ field }) => (
                <TextField select label="Departments" value={field.value} onChange={(e) => field.onChange(e.target.value)}
                  helperText={server.departmentIds ?? 'Where products of this category are listed. Leave empty for every department.'}
                  error={Boolean(server.departmentIds)}
                  slotProps={{ select: { multiple: true, renderValue: (ids) => (ids.length
                    ? departments.filter((d) => ids.includes(d.id)).map((d) => d.name).join(', ')
                    : 'Every department'), displayEmpty: true } }}>
                  {departments.map((d) => <MenuItem key={d.id} value={d.id}>{d.name}</MenuItem>)}
                </TextField>
              )} />
          )}
          {kind !== 'departments' && (
            <Controller name="featured" control={control}
              render={({ field }) => (
                <FormControlLabel control={<Switch checked={field.value} onChange={(e) => field.onChange(e.target.checked)} />} label="Feature on the home page" />
              )} />
          )}
          <Controller name="imageUrl" control={control}
            render={({ field }) => (
              <Box sx={{ maxWidth: 260 }}>
                <ImageUploader label="Image" max={1} ratio="1 / 1" value={field.value ? [field.value] : []}
                  onChange={(urls) => field.onChange(urls[0] ?? null)} error={server.imageUrl} />
              </Box>
            )} />
          <Controller name="position" control={control}
            render={({ field }) => (
              <TextField {...field} label="Position" type="number" sx={{ width: 160 }} helperText="Lower numbers come first."
                slotProps={{ htmlInput: { min: 0, max: 10000 } }} />
            )} />
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={isLoading}>{entry ? 'Save' : `Add ${config.singular}`}</Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}

const EXAMPLE = 'Size, Chest (in), Waist (in)\nS, 34-36, 28-30\nM, 38-40, 32-34';

/** The size chart shown on the product pages of a category. */
function SizeGuideDialog({ category, onClose, onSaved }) {
  const [save, { error, isLoading }] = useSaveSizeGuideMutation();
  const [text, setText] = useState(() => sizeGuideText(category.sizeGuide));
  const preview = parseSizeGuide(text);
  const server = fieldErrors(error);
  const submit = async (value) => {
    const result = await save({ id: category.id, text: value });
    if (!result.error) onSaved(value.trim() ? `Size guide saved for ${category.name}` : `Size guide removed from ${category.name}`);
  };
  return (
    <Dialog open onClose={isLoading ? undefined : onClose} maxWidth="md" fullWidth>
      <DialogTitle>Size guide for {category.name}</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 2 }}>
        <Typography sx={{ color: 'text.secondary' }}>
          Shown on the page of every product in this category, beside the sizes. Write one row per line: the headings
          first, then one row per size, with the values separated by commas. You can also paste cells straight from a
          spreadsheet.
        </Typography>
        <TextField label="Size guide" value={text} onChange={(e) => setText(e.target.value)} multiline minRows={6}
          placeholder={EXAMPLE} slotProps={{ htmlInput: { spellCheck: false, style: { fontFamily: 'inherit' } } }}
          error={Boolean(server.text)} helperText={server.text ?? 'Up to 30 sizes and 8 columns.'} />
        {preview ? (
          <Paper variant="outlined">
            <Typography variant="body2" sx={{ color: 'text.secondary', px: 2, pt: 1.5 }}>Preview</Typography>
            <SizeGuideTable guide={preview} caption={`Size guide preview for ${category.name}`} />
          </Paper>
        ) : text.trim() && <Typography variant="body2" sx={{ color: 'text.secondary' }}>Add a heading row and at least one size to see a preview.</Typography>}
        {error && !server.text && <Alert severity="error">{errorMessage(error)}</Alert>}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        {category.sizeGuide && <Button color="error" onClick={() => submit('')} disabled={isLoading} sx={{ mr: 'auto' }}>Remove guide</Button>}
        <Button onClick={onClose} disabled={isLoading}>Cancel</Button>
        <Button variant="contained" onClick={() => submit(text)} disabled={isLoading || !text.trim()}>{isLoading ? 'Saving…' : 'Save guide'}</Button>
      </DialogActions>
    </Dialog>
  );
}

function TaxonomyTable({ kind, showToast }) {
  const config = KINDS[kind];
  const { data: entries = [], isLoading, error } = useGetTaxonomyQuery(kind);
  const { data: departments = [] } = useGetTaxonomyQuery('departments', { skip: kind !== 'categories' });
  const departmentNames = (ids) => departments.filter((d) => ids.includes(d.id)).map((d) => d.name).join(', ');
  const [remove, { isLoading: deleting, error: deleteError, reset: resetDelete }] = useDeleteTaxonomyMutation();
  const [editing, setEditing] = useState(null);
  const [deleting_, setDeleting] = useState(null);
  const [guideFor, setGuideFor] = useState(null);

  const confirmDelete = async () => {
    const result = await remove({ kind, id: deleting_.id });
    if (!result.error) {
      showToast(`${deleting_.name} deleted`);
      setDeleting(null);
    }
  };

  return (
    <>
      <Box sx={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <Box sx={{ maxWidth: '70ch' }}>
          <Typography sx={{ color: 'text.secondary' }}>{config.help}</Typography>
          {config.featuredHelp && <Typography variant="body2" sx={{ color: 'text.secondary', mt: 0.5 }}>{config.featuredHelp}</Typography>}
        </Box>
        <Button variant="contained" startIcon={<Add />} onClick={() => setEditing('new')}>Add {config.singular}</Button>
      </Box>
      {error && <Alert severity="error">{errorMessage(error)}</Alert>}
      {!isLoading && entries.length === 0 ? (
        <Paper variant="outlined" sx={{ p: 4 }}>
          <Typography variant="h4" component="p">No {kind} yet</Typography>
          <Typography sx={{ color: 'text.secondary', mt: 0.5 }}>Add one to start listing products.</Typography>
        </Paper>
      ) : (
        <Paper variant="outlined">
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Name</TableCell>
                <TableCell>Web address</TableCell>
                {kind !== 'departments' && <TableCell>Home page</TableCell>}
                {kind === 'categories' && <TableCell>Departments</TableCell>}
                {kind === 'categories' && <TableCell>Size guide</TableCell>}
                <TableCell align="right">Position</TableCell>
                <TableCell align="right">Products</TableCell>
                <TableCell align="right"><Box component="span" sx={srOnly}>Actions</Box></TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {entries.map((e) => (
                <TableRow key={e.id} hover>
                  <TableCell>
                    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
                      <Box sx={{ width: 36 }}><ProductImage src={e.imageUrl} alt="" ratio="1 / 1" sx={{ borderRadius: 0.5 }} /></Box>
                      <Typography sx={{ fontWeight: 600 }}>{e.name}</Typography>
                    </Box>
                  </TableCell>
                  <TableCell sx={{ color: 'text.secondary' }}>{e.slug}</TableCell>
                  {kind !== 'departments' && <TableCell>{e.featured ? 'Featured' : ''}</TableCell>}
                  {kind === 'categories' && (
                    <TableCell sx={{ color: e.departmentIds?.length ? 'text.primary' : 'text.secondary' }}>
                      {e.departmentIds?.length ? departmentNames(e.departmentIds) : 'Every department'}
                    </TableCell>
                  )}
                  {kind === 'categories' && (
                    <TableCell sx={{ color: e.sizeGuide ? 'text.primary' : 'text.secondary' }}>
                      {e.sizeGuide ? `${e.sizeGuide.rows.length} ${e.sizeGuide.rows.length === 1 ? 'size' : 'sizes'}` : 'None'}
                    </TableCell>
                  )}
                  <TableCell align="right">{e.position}</TableCell>
                  <TableCell align="right">{e.productCount}</TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    {kind === 'categories' && (
                      <Tooltip title="Size guide">
                        <IconButton aria-label={`Size guide for ${e.name}`} onClick={() => setGuideFor(e)}><StraightenOutlined fontSize="small" /></IconButton>
                      </Tooltip>
                    )}
                    <Tooltip title="Edit"><IconButton aria-label={`Edit ${e.name}`} onClick={() => setEditing(e)}><EditOutlined fontSize="small" /></IconButton></Tooltip>
                    <Tooltip title={e.productCount ? 'Move its products elsewhere before deleting' : 'Delete'}>
                      <span>
                        <IconButton aria-label={`Delete ${e.name}`} disabled={e.productCount > 0} onClick={() => { resetDelete(); setDeleting(e); }}>
                          <DeleteOutlined fontSize="small" />
                        </IconButton>
                      </span>
                    </Tooltip>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Paper>
      )}
      {editing && (
        <EntryDialog kind={kind} entry={editing === 'new' ? null : editing} onClose={() => setEditing(null)}
          onSaved={(message) => { setEditing(null); showToast(message); }} />
      )}
      {guideFor && (
        <SizeGuideDialog category={guideFor} onClose={() => setGuideFor(null)}
          onSaved={(message) => { setGuideFor(null); showToast(message); }} />
      )}
      <ConfirmDialog open={Boolean(deleting_)} title={`Delete ${deleting_?.name}?`} confirmLabel="Delete" busy={deleting}
        onConfirm={confirmDelete} onClose={() => setDeleting(null)}>
        It is removed from the store menus and filters.
        {deleteError && <Alert severity="error" sx={{ mt: 2 }}>{errorMessage(deleteError)}</Alert>}
      </ConfirmDialog>
    </>
  );
}

export default function CatalogSetupPage() {
  const [params, setParams] = useSearchParams();
  const tab = KINDS[params.get('tab')] ? params.get('tab') : 'departments';
  const [toast, showToast] = useToast();
  return (
    <>
      <PageHeader title="Catalog setup" description="Each product belongs to one department, one category and one brand." />
      <Tabs value={tab} onChange={(_e, v) => setParams({ tab: v }, { replace: true })} sx={{ mb: 3, borderBottom: 1, borderColor: 'divider' }}>
        <Tab value="departments" label="Departments" />
        <Tab value="categories" label="Categories" />
        <Tab value="brands" label="Brands" />
      </Tabs>
      <TaxonomyTable key={tab} kind={tab} showToast={showToast} />
      {toast}
    </>
  );
}
