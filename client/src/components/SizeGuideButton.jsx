import { useState } from 'react';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import StraightenOutlined from '@mui/icons-material/StraightenOutlined';
import SizeGuideTable from './SizeGuideTable';

/** "Size guide" link that opens the category's size chart. */
export default function SizeGuideButton({ guide, category }) {
  const [open, setOpen] = useState(false);
  if (!guide) return null;
  return (
    <>
      <Button size="small" startIcon={<StraightenOutlined />} onClick={() => setOpen(true)} sx={{ ml: -0.5 }}>Size guide</Button>
      <Dialog open={open} onClose={() => setOpen(false)} maxWidth="sm" fullWidth>
        <DialogTitle>{category} size guide</DialogTitle>
        <DialogContent dividers sx={{ p: 0 }}>
          <SizeGuideTable guide={guide} caption={`${category} size guide`} />
        </DialogContent>
        <DialogActions><Button variant="contained" onClick={() => setOpen(false)}>Close</Button></DialogActions>
      </Dialog>
    </>
  );
}
