import { useState } from 'react';
import { Link as RouterLink, NavLink, Outlet, ScrollRestoration } from 'react-router';
import { useSelector } from 'react-redux';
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
import InsightsOutlined from '@mui/icons-material/InsightsOutlined';
import CheckroomOutlined from '@mui/icons-material/CheckroomOutlined';
import CategoryOutlined from '@mui/icons-material/CategoryOutlined';
import ViewCarouselOutlined from '@mui/icons-material/ViewCarouselOutlined';
import ReceiptLongOutlined from '@mui/icons-material/ReceiptLongOutlined';
import AssignmentReturnOutlined from '@mui/icons-material/AssignmentReturnOutlined';
import PeopleOutlined from '@mui/icons-material/PeopleOutlined';
import RateReviewOutlined from '@mui/icons-material/RateReviewOutlined';
import SellOutlined from '@mui/icons-material/SellOutlined';
import MailOutlined from '@mui/icons-material/MailOutlined';
import StorefrontOutlined from '@mui/icons-material/StorefrontOutlined';
import { selectUser } from '../../app/authSlice';
import { STORE_NAME } from '../../config';
import { palette } from '../../theme';

const WIDTH = 232;
const NAV = [
  { to: '/admin', label: 'Dashboard', icon: <InsightsOutlined />, end: true },
  { to: '/admin/orders', label: 'Orders', icon: <ReceiptLongOutlined /> },
  { to: '/admin/returns', label: 'Returns', icon: <AssignmentReturnOutlined /> },
  { to: '/admin/products', label: 'Products', icon: <CheckroomOutlined /> },
  { to: '/admin/catalog', label: 'Catalog setup', icon: <CategoryOutlined /> },
  { to: '/admin/homepage', label: 'Homepage', icon: <ViewCarouselOutlined /> },
  { to: '/admin/discounts', label: 'Discount codes', icon: <SellOutlined /> },
  { to: '/admin/reviews', label: 'Reviews', icon: <RateReviewOutlined /> },
  { to: '/admin/users', label: 'Users', icon: <PeopleOutlined /> },
  { to: '/admin/emails', label: 'Emails', icon: <MailOutlined /> },
];

function Nav({ onNavigate }) {
  const user = useSelector(selectUser);
  return (
    <Box sx={{ display: 'flex', flexDirection: 'column', height: '100%', bgcolor: palette.ink, color: '#FFFFFF' }}>
      <Box sx={{ px: 2.5, py: 2.5 }}>
        <Typography variant="h4" component="p" sx={{ color: '#FFFFFF' }}>{STORE_NAME}</Typography>
        <Typography variant="body2" sx={{ color: 'rgba(255,255,255,0.7)' }}>Admin</Typography>
      </Box>
      <List component="nav" aria-label="Admin" sx={{ px: 1, flex: 1 }}>
        {NAV.map((item) => (
          <ListItemButton key={item.to} component={NavLink} to={item.to} end={item.end} onClick={onNavigate}
            sx={{
              borderRadius: 1, mb: 0.25, color: 'rgba(255,255,255,0.82)',
              '& .MuiListItemIcon-root': { color: 'inherit', minWidth: 38 },
              '&:hover': { bgcolor: 'rgba(255,255,255,0.08)' },
              '&.active': { bgcolor: 'rgba(255,255,255,0.12)', color: '#FFFFFF', boxShadow: `inset 3px 0 0 ${palette.stitch}` },
              '&:focus-visible': { outline: `2px solid ${palette.stitch}`, outlineOffset: -2 },
            }}>
            <ListItemIcon>{item.icon}</ListItemIcon>
            <ListItemText primary={item.label} slotProps={{ primary: { sx: { fontWeight: 600 } } }} />
          </ListItemButton>
        ))}
      </List>
      <Box sx={{ px: 1, pb: 2 }}>
        <ListItemButton component={RouterLink} to="/" sx={{ borderRadius: 1, color: 'rgba(255,255,255,0.82)', '& .MuiListItemIcon-root': { color: 'inherit', minWidth: 38 } }}>
          <ListItemIcon><StorefrontOutlined /></ListItemIcon>
          <ListItemText primary="View store" />
        </ListItemButton>
        <Typography variant="body2" sx={{ px: 2, pt: 1, color: 'rgba(255,255,255,0.6)', overflow: 'hidden', textOverflow: 'ellipsis' }}>
          {user?.email}
        </Typography>
      </Box>
    </Box>
  );
}

export default function AdminLayout() {
  const [open, setOpen] = useState(false);
  return (
    <Box sx={{ display: 'flex', minHeight: '100vh' }}>
      <Box component="aside" sx={{ width: WIDTH, flexShrink: 0, display: { xs: 'none', md: 'block' } }}>
        <Box sx={{ position: 'fixed', width: WIDTH, top: 0, bottom: 0 }}><Nav /></Box>
      </Box>
      <Drawer open={open} onClose={() => setOpen(false)} sx={{ display: { md: 'none' } }}
        slotProps={{ paper: { sx: { width: WIDTH, border: 0 } } }}>
        <Nav onNavigate={() => setOpen(false)} />
      </Drawer>
      <Box sx={{ flex: 1, minWidth: 0 }}>
        <AppBar position="sticky" sx={{ display: { md: 'none' } }}>
          <Toolbar>
            <IconButton edge="start" onClick={() => setOpen(true)} aria-label="Open admin menu"><MenuIcon /></IconButton>
            <Typography variant="h5" component="p" sx={{ ml: 1 }}>{STORE_NAME} admin</Typography>
          </Toolbar>
        </AppBar>
        <Box component="main" sx={{ p: { xs: 2, md: 4 }, maxWidth: 1400 }}>
          <Outlet />
        </Box>
      </Box>
      <ScrollRestoration />
    </Box>
  );
}
