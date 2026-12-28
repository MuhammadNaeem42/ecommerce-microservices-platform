import { useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Checkbox from '@mui/material/Checkbox';
import Container from '@mui/material/Container';
import Drawer from '@mui/material/Drawer';
import FormControlLabel from '@mui/material/FormControlLabel';
import MenuItem from '@mui/material/MenuItem';
import Pagination from '@mui/material/Pagination';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import TuneIcon from '@mui/icons-material/Tune';
import SearchOff from '@mui/icons-material/SearchOff';
import { useGetFiltersQuery, useGetProductsQuery } from '../api/catalogApi';
import { errorMessage } from '../api/api';
import EmptyState from '../components/EmptyState';
import ProductGrid from '../components/ProductGrid';

const PAGE_SIZE = 24;
const FILTER_KEYS = ['department', 'category', 'brand', 'price', 'sizes', 'colors'];
const split = (v) => (v ? v.split(',').filter(Boolean) : []);

/** Sizes as a grid of small buttons: quicker to scan than a long list of checkboxes. */
function SizeFacet({ values, selected, onToggle }) {
  const visible = values.filter((v) => v.count > 0 || selected.includes(v.id));
  if (!visible.length) return null;
  return (
    <Box component="fieldset" sx={{ border: 0, p: 0, m: 0, mb: 3 }}>
      <Typography component="legend" variant="h6" sx={{ mb: 1 }}>Size</Typography>
      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 0.75 }}>
        {visible.map((v) => {
          const on = selected.includes(v.id);
          return (
            <Button key={v.id} size="small" variant={on ? 'contained' : 'outlined'} aria-pressed={on}
              aria-label={`${v.name}, ${v.count} ${v.count === 1 ? 'product' : 'products'}`}
              onClick={() => onToggle('sizes', v.id)}
              sx={{ minWidth: 48, px: 1, fontWeight: 700, ...(on ? {} : { borderColor: 'divider', color: 'text.primary' }) }}>
              {v.name}
            </Button>
          );
        })}
      </Box>
    </Box>
  );
}

function FacetGroup({ title, param, values, selected, onToggle }) {
  const [expanded, setExpanded] = useState(false);
  const visible = values.filter((v) => v.count > 0 || selected.includes(v.id));
  if (!visible.length) return null;
  const shown = expanded ? visible : visible.slice(0, 8);
  return (
    <Box component="fieldset" sx={{ border: 0, p: 0, m: 0, mb: 3 }}>
      <Typography component="legend" variant="h6" sx={{ mb: 0.5 }}>{title}</Typography>
      {shown.map((v) => (
        <FormControlLabel
          key={v.id}
          sx={{ display: 'flex', mr: 0, '& .MuiFormControlLabel-label': { flex: 1, display: 'flex', justifyContent: 'space-between', gap: 1 } }}
          control={<Checkbox size="small" checked={selected.includes(v.id)} onChange={() => onToggle(param, v.id)} />}
          label={<><span>{v.name}</span><Typography component="span" variant="body2" sx={{ color: 'text.secondary' }}>{v.count}</Typography></>}
        />
      ))}
      {visible.length > 8 && (
        <Button size="small" onClick={() => setExpanded((e) => !e)} sx={{ px: 0.5 }}>
          {expanded ? 'Show fewer' : `Show all ${visible.length}`}
        </Button>
      )}
    </Box>
  );
}

export default function ProductListPage() {
  const [params, setParams] = useSearchParams();
  const [filtersOpen, setFiltersOpen] = useState(false);
  const filter = Object.fromEntries([...FILTER_KEYS, 'q'].map((k) => [k, params.get(k) ?? undefined]));
  const sort = params.get('sort') ?? 'newest';
  const page = Math.max(1, Number(params.get('page') ?? 1));

  const products = useGetProductsQuery({ ...filter, sort, page: page - 1, size: PAGE_SIZE });
  const filters = useGetFiltersQuery(filter);

  const update = (changes) => {
    const next = new URLSearchParams(params);
    Object.entries(changes).forEach(([k, v]) => (v ? next.set(k, v) : next.delete(k)));
    if (!('page' in changes)) next.delete('page');
    setParams(next);
  };
  const toggle = (param, id) => {
    const current = split(params.get(param));
    update({ [param]: (current.includes(id) ? current.filter((x) => x !== id) : [...current, id]).join(',') });
  };
  const clearAll = () => setParams(params.get('q') ? { q: params.get('q') } : {});
  const activeCount = FILTER_KEYS.reduce((n, k) => n + split(params.get(k)).length, 0);

  const title = useMemo(() => {
    if (filter.q) return `Results for “${filter.q}”`;
    const f = filters.data;
    const pick = (list, key) => {
      const ids = split(params.get(key));
      return ids.length === 1 ? list?.find((x) => x.id === ids[0])?.name : null;
    };
    const parts = [pick(f?.departments, 'department'), pick(f?.categories, 'category') ?? pick(f?.brands, 'brand')].filter(Boolean);
    return parts.length ? parts.join(' ') : 'All products';
  }, [filter.q, filters.data, params]);

  const facets = filters.data && (
    <Box>
      <FacetGroup title="Department" param="department" values={filters.data.departments} selected={split(params.get('department'))} onToggle={toggle} />
      <FacetGroup title="Category" param="category" values={filters.data.categories} selected={split(params.get('category'))} onToggle={toggle} />
      <FacetGroup title="Brand" param="brand" values={filters.data.brands} selected={split(params.get('brand'))} onToggle={toggle} />
      <SizeFacet values={filters.data.sizes ?? []} selected={split(params.get('sizes'))} onToggle={toggle} />
      <FacetGroup title="Colour" param="colors" values={filters.data.colors ?? []} selected={split(params.get('colors'))} onToggle={toggle} />
      <FacetGroup title="Price" param="price" values={filters.data.prices} selected={split(params.get('price'))} onToggle={toggle} />
      {activeCount > 0 && <Button onClick={clearAll}>Clear filters</Button>}
    </Box>
  );

  const total = products.data?.total ?? 0;
  const pages = Math.ceil(total / PAGE_SIZE);

  return (
    <Container maxWidth="xl" sx={{ pt: { xs: 3, md: 5 } }}>
      <Box sx={{ display: 'flex', flexWrap: 'wrap', alignItems: 'flex-end', gap: 2, mb: 3 }}>
        <Box sx={{ flex: 1, minWidth: 240 }}>
          <Typography variant="h1" sx={{ fontSize: { xs: '2rem', md: '2.5rem' } }}>{title}</Typography>
          <Typography sx={{ color: 'text.secondary', mt: 0.5 }}>
            {products.isFetching && !products.data ? 'Loading…' : `${total} ${total === 1 ? 'product' : 'products'}`}
          </Typography>
        </Box>
        <Button variant="outlined" startIcon={<TuneIcon />} onClick={() => setFiltersOpen(true)} sx={{ display: { md: 'none' } }}>
          Filters{activeCount ? ` (${activeCount})` : ''}
        </Button>
        <TextField select label="Sort by" value={sort} onChange={(e) => update({ sort: e.target.value })} sx={{ width: 220 }}>
          {(filters.data?.sorts ?? [{ id: 'newest', label: 'Newest' }]).map((s) => <MenuItem key={s.id} value={s.id}>{s.label}</MenuItem>)}
        </TextField>
      </Box>

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '240px 1fr' }, gap: { md: 5 } }}>
        <Box component="aside" aria-label="Filters" sx={{ display: { xs: 'none', md: 'block' } }}>{facets}</Box>
        <Box>
          {products.error && <Alert severity="error">{errorMessage(products.error)}</Alert>}
          {!products.error && !products.isLoading && total === 0 ? (
            <EmptyState icon={<SearchOff />} title="Nothing matches"
              action={activeCount > 0 && <Button variant="contained" onClick={clearAll}>Clear filters</Button>}>
              {activeCount > 0 ? 'Try removing a filter.' : 'Try another search term or browse a department.'}
            </EmptyState>
          ) : (
            <Box sx={{ opacity: products.isFetching ? 0.6 : 1, transition: 'opacity 150ms' }}>
              <ProductGrid products={products.data?.items ?? []} loading={products.isLoading} columns={{ xs: 2, sm: 3, xl: 4 }} />
            </Box>
          )}
          {pages > 1 && (
            <Pagination
              count={pages}
              page={page}
              onChange={(_e, p) => { update({ page: String(p) }); window.scrollTo({ top: 0 }); }}
              sx={{ mt: 5, display: 'flex', justifyContent: 'center' }}
            />
          )}
        </Box>
      </Box>

      <Drawer anchor="right" open={filtersOpen} onClose={() => setFiltersOpen(false)}>
        <Box sx={{ width: 300, p: 3 }}>
          <Typography variant="h3" sx={{ mb: 2 }}>Filters</Typography>
          {facets}
          <Button variant="contained" fullWidth sx={{ mt: 2 }} onClick={() => setFiltersOpen(false)}>Show {total} products</Button>
        </Box>
      </Drawer>
    </Container>
  );
}
