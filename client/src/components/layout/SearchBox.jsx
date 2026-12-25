import { useEffect, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import Autocomplete from '@mui/material/Autocomplete';
import InputAdornment from '@mui/material/InputAdornment';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import SearchIcon from '@mui/icons-material/Search';
import { useGetSuggestionsQuery } from '../../api/searchApi';

const KIND_LABEL = {
  department: 'Department',
  category: 'Category',
  brand: 'Brand',
  'department-category': 'Category',
  'department-brand': 'Brand',
  product: 'Product',
};

function useDebounced(value, delay) {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), delay);
    return () => clearTimeout(t);
  }, [value, delay]);
  return debounced;
}

export default function SearchBox({ onDone }) {
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const [input, setInput] = useState(params.get('q') ?? '');
  const [open, setOpen] = useState(false);
  const term = useDebounced(input.trim(), 180);
  const { data: suggestions = [], isFetching } = useGetSuggestionsQuery(term, { skip: !open });

  const go = (query) => {
    setOpen(false);
    navigate(`/products?${query}`);
    onDone?.();
  };

  return (
    <Autocomplete
      freeSolo
      open={open}
      onOpen={() => setOpen(true)}
      onClose={() => setOpen(false)}
      options={suggestions}
      filterOptions={(x) => x}
      loading={isFetching}
      getOptionLabel={(o) => (typeof o === 'string' ? o : o.label)}
      inputValue={input}
      onInputChange={(_e, value) => setInput(value)}
      onChange={(_e, value) => {
        if (!value) return;
        if (typeof value === 'string') {
          if (value.trim()) go(`q=${encodeURIComponent(value.trim())}`);
        } else {
          go(value.query);
        }
      }}
      renderOption={(props, option) => {
        const { key, ...rest } = props;
        return (
          <li key={key} {...rest} style={{ display: 'flex', justifyContent: 'space-between', gap: 16 }}>
            <span>{option.label}</span>
            <Typography component="span" variant="body2" sx={{ color: 'text.secondary' }}>
              {KIND_LABEL[option.kind] ?? ''}
            </Typography>
          </li>
        );
      }}
      noOptionsText={term ? 'Press Enter to search for this' : 'Start typing to search'}
      sx={{ width: '100%' }}
      renderInput={(inputParams) => (
        <TextField
          {...inputParams}
          placeholder="Search products, brands and categories"
          slotProps={{
            // MUI 9 hands the Autocomplete wiring (value, key handling, refs) over in slotProps;
            // extend those objects, never replace them.
            ...inputParams.slotProps,
            htmlInput: { ...inputParams.slotProps.htmlInput, 'aria-label': 'Search the store' },
            input: {
              ...inputParams.slotProps.input,
              startAdornment: (
                <InputAdornment position="start">
                  <SearchIcon fontSize="small" />
                </InputAdornment>
              ),
            },
          }}
          sx={{ '& .MuiOutlinedInput-root': { bgcolor: '#FFFFFF' } }}
        />
      )}
    />
  );
}
