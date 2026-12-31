import { useRef, useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import CircularProgress from '@mui/material/CircularProgress';
import IconButton from '@mui/material/IconButton';
import Tooltip from '@mui/material/Tooltip';
import Typography from '@mui/material/Typography';
import AddPhotoAlternateOutlined from '@mui/icons-material/AddPhotoAlternateOutlined';
import ArrowBack from '@mui/icons-material/ArrowBack';
import ArrowForward from '@mui/icons-material/ArrowForward';
import Close from '@mui/icons-material/Close';
import { useUploadImageMutation } from '../../api/catalogApi';
import { errorMessage } from '../../api/api';
import ProductImage from '../../components/ProductImage';
import { palette } from '../../theme';

const ACCEPT = 'image/jpeg,image/png,image/gif,image/webp';
const MAX_BYTES = 5 * 1024 * 1024;

/**
 * Uploads images to the catalog service and keeps their URLs in order. With max=1 it behaves as a single
 * image picker. The first image is the one shoppers see on product cards. seller: upload as a marketplace seller.
 */
export default function ImageUploader({ value = [], onChange, max = 8, ratio = '4 / 5', label = 'Images', error, seller = false,
  columns = 'repeat(auto-fill, minmax(120px, 1fr))' }) {
  const input = useRef(null);
  const [upload] = useUploadImageMutation();
  const [uploading, setUploading] = useState(0);
  const [problem, setProblem] = useState(null);
  const [dragging, setDragging] = useState(false);

  const addFiles = async (files) => {
    setProblem(null);
    const room = max - value.length;
    const picked = Array.from(files).slice(0, max === 1 ? 1 : room);
    if (!picked.length) return;
    const tooBig = picked.find((f) => f.size > MAX_BYTES);
    if (tooBig) {
      setProblem(`${tooBig.name} is larger than 5 MB.`);
      return;
    }
    setUploading(picked.length);
    const urls = [];
    for (const file of picked) {
      const result = await upload(seller ? { file, seller: true } : file);
      if (result.error) {
        setProblem(`${file.name}: ${errorMessage(result.error)}`);
        break;
      }
      urls.push(result.data.url);
    }
    setUploading(0);
    if (urls.length) onChange(max === 1 ? urls.slice(0, 1) : [...value, ...urls]);
  };

  const move = (index, delta) => {
    const next = [...value];
    const [item] = next.splice(index, 1);
    next.splice(index + delta, 0, item);
    onChange(next);
  };

  const canAdd = max === 1 || value.length < max;

  return (
    <Box>
      <Typography variant="subtitle1" sx={{ mb: 1 }}>{label}</Typography>
      <Box sx={{ display: 'grid', gridTemplateColumns: columns, gap: 1.5 }}>
        {value.map((url, i) => (
          <Box key={url} sx={{ position: 'relative' }}>
            <ProductImage src={url} alt={`Image ${i + 1}`} ratio={ratio} sx={{ borderRadius: 1, border: 1, borderColor: 'divider' }} />
            {i === 0 && max > 1 && (
              <Typography variant="caption" sx={{ position: 'absolute', left: 6, top: 6, bgcolor: palette.ink, color: '#FFFFFF', px: 0.75, borderRadius: 0.5, fontWeight: 700 }}>
                Cover
              </Typography>
            )}
            <Box sx={{ position: 'absolute', right: 4, top: 4, display: 'flex', gap: 0.5 }}>
              <Tooltip title="Remove"><IconButton size="small" aria-label={`Remove image ${i + 1}`} onClick={() => onChange(value.filter((u) => u !== url))}
                sx={{ bgcolor: '#FFFFFF', '&:hover': { bgcolor: '#FFFFFF' } }}><Close fontSize="small" /></IconButton></Tooltip>
            </Box>
            {max > 1 && value.length > 1 && (
              <Box sx={{ display: 'flex', justifyContent: 'space-between', mt: 0.5 }}>
                <IconButton size="small" aria-label={`Move image ${i + 1} earlier`} disabled={i === 0} onClick={() => move(i, -1)}><ArrowBack fontSize="small" /></IconButton>
                <IconButton size="small" aria-label={`Move image ${i + 1} later`} disabled={i === value.length - 1} onClick={() => move(i, 1)}><ArrowForward fontSize="small" /></IconButton>
              </Box>
            )}
          </Box>
        ))}
        {canAdd && (
          <Box
            component="button"
            type="button"
            onClick={() => input.current?.click()}
            onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
            onDragLeave={() => setDragging(false)}
            onDrop={(e) => { e.preventDefault(); setDragging(false); addFiles(e.dataTransfer.files); }}
            disabled={uploading > 0}
            sx={{
              aspectRatio: ratio, border: '2px dashed', borderColor: error ? 'error.main' : dragging ? palette.ink : palette.line,
              borderRadius: 1, bgcolor: dragging ? '#FFFFFF' : 'transparent', color: 'text.secondary', cursor: 'pointer',
              display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 0.5, font: 'inherit',
              '&:hover': { borderColor: palette.slate, color: palette.ink },
              '&:focus-visible': { outline: `2px solid ${palette.ink}`, outlineOffset: 2 },
            }}
          >
            {uploading ? <CircularProgress size={24} /> : <AddPhotoAlternateOutlined />}
            <Typography variant="body2" sx={{ fontWeight: 600 }}>
              {uploading ? 'Uploading…' : max === 1 && value.length ? 'Replace' : 'Add image'}
            </Typography>
          </Box>
        )}
      </Box>
      <input ref={input} type="file" accept={ACCEPT} multiple={max > 1} hidden
        onChange={(e) => { addFiles(e.target.files); e.target.value = ''; }} />
      <Typography variant="body2" sx={{ color: error ? 'error.main' : 'text.secondary', mt: 1 }}>
        {error ?? `JPEG, PNG, GIF or WebP up to 5 MB${max > 1 ? `, at most ${max}. Drag images here or choose files.` : '.'}`}
      </Typography>
      {problem && <Alert severity="error" sx={{ mt: 1 }} action={<Button color="inherit" size="small" onClick={() => setProblem(null)}>Dismiss</Button>}>{problem}</Alert>}
    </Box>
  );
}
