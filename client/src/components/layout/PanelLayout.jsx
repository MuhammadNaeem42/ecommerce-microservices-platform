import { useState } from 'react';
import { Link as RouterLink, NavLink, ScrollRestoration } from 'react-router';
import AppBar from '@mui/material/AppBar';
import Box from '@mui/material/Box';
import Drawer from '@mui/material/Drawer';
import IconButton from '@mui/material/IconButton';
import List from '@mui/material/List';
import ListItemButton from '@mui/material/ListItemButton';
import ListItemIcon from '@mui/material/ListItemIcon';
import ListItemText from '@mui/material/ListItemText';
import Toolbar from '@mui/material/Toolbar';
import Typography from '@mui/material/Typography';
import MenuIcon from '@mui/icons-material/Menu';
import StorefrontOutlined from '@mui/icons-material/StorefrontOutlined';
import { palette } from '../../theme';

const WIDTH = 232;
const itemSx = {
  borderRadius: 1, mb: 0.25, color: 'rgba(255,255,255,0.82)',
  '& .MuiListItemIcon-root': { color: 'inherit', minWidth: 38 },
  '&:hover': { bgcolor: 'rgba(255,255,255,0.08)' },
  '&.active': { bgcolor: 'rgba(255,255,255,0.12)', color: '#FFFFFF', boxShadow: `inset 3px 0 0 ${palette.stitch}` },
  '&:focus-visible': { outline: `2px solid ${palette.stitch}`, outlineOffset: -2 },
};

/**
 * The frame of a back office: the admin panel and each seller's panel. nav: { to, label, icon, end, badge } where
 * badge is a number to show beside the label (nothing when 0); links: extra links at the foot of the sidebar.
 */
export default function PanelLayout({ title, caption, label, nav, links = [], footer, mobileTitle, children }) {
  const [open, setOpen] = useState(false);
  const sidebar = (onNavigate) => (
    <Box sx={{ display: 'flex', flexDirection: 'column', height: '100%', bgcolor: palette.ink, color: '#FFFFFF' }}>
      <Box sx={{ px: 2.5, py: 2.5 }}>
        <Typography variant="h4" component="p" sx={{ color: '#FFFFFF', overflowWrap: 'anywhere' }}>{title}</Typography>
        <Typography variant="body2" sx={{ color: 'rgba(255,255,255,0.7)' }}>{caption}</Typography>
      </Box>
      <List component="nav" aria-label={label} sx={{ px: 1, flex: 1, overflowY: 'auto' }}>
        {nav.map((item) => (
          <ListItemButton key={item.to} component={NavLink} to={item.to} end={item.end} onClick={onNavigate} sx={itemSx}>
            <ListItemIcon>{item.icon}</ListItemIcon>
            <ListItemText primary={item.label} slotProps={{ primary: { sx: { fontWeight: 600 } } }} />
            {item.badge > 0 && (
              <Box component="span" aria-label={`${item.badge} waiting`}
                sx={{ minWidth: 22, px: 0.75, borderRadius: 11, bgcolor: palette.stitch, color: palette.ink, fontSize: 12, fontWeight: 700, textAlign: 'center', lineHeight: '22px' }}>
                {item.badge}
              </Box>
            )}
          </ListItemButton>
        ))}
      </List>
      <Box sx={{ px: 1, pb: 2 }}>
        {links.map((l) => (
          <ListItemButton key={l.to} component={RouterLink} to={l.to} onClick={onNavigate} sx={itemSx}>
            <ListItemIcon>{l.icon}</ListItemIcon>
            <ListItemText primary={l.label} />
          </ListItemButton>
        ))}
        <ListItemButton component={RouterLink} to="/" onClick={onNavigate} sx={itemSx}>
          <ListItemIcon><StorefrontOutlined /></ListItemIcon>
          <ListItemText primary="View store" />
        </ListItemButton>
        {footer && (
          <Typography variant="body2" component="div" sx={{ px: 2, pt: 1, color: 'rgba(255,255,255,0.6)', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {footer}
          </Typography>
        )}
      </Box>
    </Box>
  );

  return (
    <Box sx={{ display: 'flex', minHeight: '100vh' }}>
      <Box component="aside" sx={{ width: WIDTH, flexShrink: 0, display: { xs: 'none', md: 'block' } }}>
        <Box sx={{ position: 'fixed', width: WIDTH, top: 0, bottom: 0 }}>{sidebar()}</Box>
      </Box>
      <Drawer open={open} onClose={() => setOpen(false)} sx={{ display: { md: 'none' } }}
        slotProps={{ paper: { sx: { width: WIDTH, border: 0 } } }}>
        {sidebar(() => setOpen(false))}
      </Drawer>
      <Box sx={{ flex: 1, minWidth: 0 }}>
        <AppBar position="sticky" sx={{ display: { md: 'none' } }}>
          <Toolbar>
            <IconButton edge="start" onClick={() => setOpen(true)} aria-label={`Open ${label.toLowerCase()} menu`}><MenuIcon /></IconButton>
            <Typography variant="h5" component="p" sx={{ ml: 1, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{mobileTitle ?? title}</Typography>
          </Toolbar>
        </AppBar>
        <Box component="main" sx={{ p: { xs: 2, md: 4 }, maxWidth: 1400 }}>
          {children}
        </Box>
      </Box>
      <ScrollRestoration />
    </Box>
  );
}
